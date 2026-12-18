package com.runner.app.tools

import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Корзина: обратимая история файловых операций агента.
 *
 * Зачем это нужно. Агент умеет удалять и перемещать файлы, а модель ошибается.
 * Пока операции были безвозвратными, единственной защитой оставался диалог
 * подтверждения — то есть пользователь был зажат между «терпеть шторку на каждое
 * действие» и «снять её и рискнуть». Корзина убирает эту вилку: ошибку можно
 * откатить, поэтому подтверждения разрешено ослаблять.
 *
 * Запись описывает ОДНУ операцию и может быть трёх видов:
 *
 * - **Удаление.** Объекты физически лежат внутри корзины
 *   (`items/<id>/<слот>/<имя>`), `storedInTrash = true`. Они занимают место,
 *   и именно они удаляются безвозвратно при очистке.
 * - **Перемещение.** Объекты стоят на новых местах, корзина их не занимает
 *   (`storedInTrash = false`). Запись хранит только пару «откуда → куда»,
 *   чтобы перемещение можно было откатить.
 * - **Перезапись.** Прежняя версия файла лежит в корзине (занимает место),
 *   а сам файл никуда не исчезал — на его месте уже новый текст. Откат
 *   записывает прежнее содержимое обратно, а не переносит файл.
 *   У перезаписи есть явное поле `op` в журнале: вывести вид из расположения
 *   объектов здесь нельзя — содержимое лежит и в корзине, и на месте файла.
 *
 * Удаление и перемещение вид записи не хранят: он выводится из расположения
 * объектов. Так не бывает расхождения между флагом и фактическим положением файла.
 *
 * Раскладка на диске:
 *
 * ```
 * /storage/emulated/0/.runner-trash/
 *   manifest.json              — журнал операций
 *   items/<id>/<слот>/<имя>    — объекты удалённого
 * ```
 *
 * Каталог начинается с точки, поэтому не мозолит глаза в галерее и файловых
 * менеджерах. Аналитические тулы его пропускают (см. `findLargestFiles`,
 * `searchFiles`) — иначе удалённое всплывало бы в «самых тяжёлых файлах».
 */
object TrashStore {

    const val DIR_NAME = ".runner-trash"
    private const val MANIFEST = "manifest.json"
    private const val ITEMS_DIR = "items"

    /** Маркер в выводе инструмента: по нему UI находит, что можно откатить. */
    const val ID_PREFIX = "trash_id:"

    /** Маркер «эту запись уже откатили»: кнопка отмены больше не показывается. */
    const val RESTORED_PREFIX = "trash_restored:"

    /**
     * Файлы больше этого размера при перезаписи не версионируются: копия
     * стоила бы столько же места, сколько сам файл, а такой обмен скрытым
     * образом удваивал бы занятое место. Ограничение честно проговаривается
     * в выводе инструмента и в диалоге подтверждения.
     */
    const val OVERWRITE_BACKUP_LIMIT_BYTES: Long = 25L * 1024 * 1024

    /** Разбор маркера: id и, для перемещений и перезаписей, признак вида операции. */
    private val MARKER_REGEX = Regex("""(?m)^trash_id:\s*([A-Za-z0-9\-]+)(?:\s+kind=(\w+))?\s*$""")

    private const val KIND_MOVE = "move"
    private const val KIND_OVERWRITE = "overwrite"

    /** Вид записи: удаление (объект в корзине), перемещение или перезапись. */
    enum class EntryKind { DELETE, MOVE, OVERWRITE }

    /**
     * Объект операции.
     *
     * [originalPath] — откуда объект взялся и куда его вернёт отмена.
     * [currentPath] — где он находится сейчас.
     * [storedInTrash] — лежит ли он внутри корзины, то есть занимает ли место.
     */
    data class TrashItem(
        val originalPath: String,
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val fileCount: Int,
        val currentPath: String,
        val storedInTrash: Boolean
    )

    data class TrashEntry(
        val id: String,
        val at: Long,
        val items: List<TrashItem>,
        /** Занятые корзиной байты. У перемещений — ноль: объекты стоят на новых местах. */
        val totalBytes: Long,
        /**
         * Явно объявленный вид записи. null — вид выводится из расположения
         * объектов (старые записи журнала и записи об удалении/перемещении).
         * Перезапись так вывести нельзя: прежняя версия лежит в корзине
         * (`storedInTrash = true`), но файл на месте, и откат у неё другой.
         */
        val declaredKind: EntryKind? = null
    ) {
        val fileCount: Int get() = items.sumOf { it.fileCount }

        /** Удаление, если хотя бы один объект реально лежит в корзине. */
        val kind: EntryKind
            get() = declaredKind
                ?: if (items.any { it.storedInTrash }) EntryKind.DELETE else EntryKind.MOVE

        val isMove: Boolean get() = kind == EntryKind.MOVE
        val isOverwrite: Boolean get() = kind == EntryKind.OVERWRITE
    }

    data class TrashResult(
        val entry: TrashEntry?,
        val movedNames: List<String>,
        val failedNames: List<String>
    )

    data class RestoreOutcome(
        val restored: Int,
        val failed: Int,
        /** Объекты, которым при возврате пришлось дать новое имя (место было занято). */
        val renamedTo: List<String>
    )

    /** Ссылка на запись, которую можно откатить, из вывода инструмента. */
    data class UndoRef(val entryId: String, val kind: EntryKind) {
        val isMove: Boolean get() = kind == EntryKind.MOVE
        val isOverwrite: Boolean get() = kind == EntryKind.OVERWRITE
    }

    /** Корень корзины. Всегда внутри общей памяти, иначе файловые тулы до него не дойдут. */
    fun root(): File = File(Environment.getExternalStorageDirectory(), DIR_NAME)

    /** Путь ведёт внутрь корзины? Нужно, чтобы не «удалить» саму корзину. */
    fun isTrashPath(file: File): Boolean {
        val rootPath = try {
            root().canonicalPath
        } catch (e: Exception) {
            root().absolutePath
        }
        val path = try {
            file.canonicalPath
        } catch (e: Exception) {
            file.absolutePath
        }
        return path == rootPath || path.startsWith("$rootPath/")
    }

    // --- Чтение состояния ---

    /** Записи журнала, новые сверху. */
    @Synchronized
    fun list(): List<TrashEntry> = readManifest().sortedByDescending { it.at }

    /** Сколько места занимает корзина. Записи о перемещениях не считаются. */
    @Synchronized
    fun totalBytes(): Long = readManifest().sumOf { it.totalBytes }

    // --- Запись операций ---

    /**
     * Переносит объекты в корзину одной записью (удаление).
     *
     * Частичный успех допускается и честно возвращается в [TrashResult]: если
     * объект занят другим приложением, остальные всё равно попадут в корзину,
     * а пользователь увидит, что именно не удалось.
     */
    @Synchronized
    fun moveToTrash(files: List<File>): TrashResult {
        val failed = files.filterNot { it.exists() }.map { it.name }.toMutableList()
        val candidates = files.filter { it.exists() }
        if (candidates.isEmpty()) {
            return TrashResult(null, emptyList(), failed)
        }

        val id = newEntryId()
        val entryRoot = File(File(root(), ITEMS_DIR), id)
        if (!entryRoot.mkdirs() && !entryRoot.isDirectory) {
            return TrashResult(null, emptyList(), failed + candidates.map { it.name })
        }

        val items = mutableListOf<TrashItem>()
        val moved = mutableListOf<String>()

        candidates.forEachIndexed { index, source ->
            val slot = File(entryRoot, index.toString())
            if (!slot.mkdirs() && !slot.isDirectory) {
                failed += source.name
                return@forEachIndexed
            }

            val destination = File(slot, source.name)
            val moveOutcome = moveFileDetailed(source, destination)
            if (moveOutcome == MoveOutcome.COPY_FAILED) {
                // Копирование сорвалось до удаления исходника: слот можно безопасно убрать.
                slot.deleteRecursively()
                failed += source.name
                return@forEachIndexed
            }

            // При SOURCE_DELETE_PARTIAL часть исходных файлов уже удалена, поэтому
            // НИКОГДА не удаляем slot: в destination лежит полная резервная копия.
            items += TrashItem(
                originalPath = source.absolutePath,
                name = source.name,
                isDirectory = destination.isDirectory,
                sizeBytes = sizeOf(destination),
                fileCount = fileCountOf(destination),
                currentPath = destination.absolutePath,
                storedInTrash = true
            )
            if (moveOutcome == MoveOutcome.MOVED) {
                moved += source.name
            } else {
                failed += source.name
            }
        }

        if (items.isEmpty()) {
            entryRoot.deleteRecursively()
            return TrashResult(null, emptyList(), failed)
        }

        val entry = TrashEntry(
            id = id,
            at = System.currentTimeMillis(),
            items = items,
            totalBytes = items.sumOf { it.sizeBytes }
        )

        val manifest = readManifestForWrite()
        if (manifest == null) {
            rollbackFailedTrashEntry(entry, id)
            return TrashResult(null, emptyList(), (failed + moved).distinct())
        }
        manifest.add(0, entry)
        if (!writeManifest(manifest)) {
            // Журнал не записался — возвращаем объекты на исходные места.
            // Оставить их в items/ без записи нельзя: подметание сирот сочло бы
            // их мусором, и данные пропали бы молча. Лучше честно провалить
            // удаление, чем сделать вид, что оно прошло.
            rollbackFailedTrashEntry(entry, id)
            return TrashResult(null, emptyList(), (failed + moved).distinct())
        }

        return TrashResult(entry, moved, failed)
    }

    private fun rollbackFailedTrashEntry(entry: TrashEntry, entryId: String) {
        var allRolledBack = true
        entry.items.forEach { item ->
            val payload = File(item.currentPath)
            if (payload.exists()) {
                val target = File(item.originalPath)
                if (target.exists()) {
                    // Часть исходника оставалась на месте — оставляем резервную копию в корзине.
                    allRolledBack = false
                } else if (moveFileDetailed(payload, target) != MoveOutcome.MOVED) {
                    allRolledBack = false
                }
            }
        }
        if (allRolledBack) {
            File(File(root(), ITEMS_DIR), entryId).deleteRecursively()
        }
    }

    /**
     * Записывает уже выполненные перемещения, чтобы их можно было откатить.
     *
     * Диск не трогает: файлы уже на новых местах, здесь только журнал.
     * Поэтому при неудачной записи терять нечего — объекты остаются там, куда
     * их положили, и метод просто возвращает null.
     *
     * [pairs] — пары «исходное расположение → новое расположение».
     */
    @Synchronized
    fun recordMove(pairs: List<Pair<File, File>>): TrashEntry? {
        // Пишем только то, что действительно уехало: если перемещение не удалось,
        // откатывать нечего, а запись с недостоверным «куда» только запутала бы.
        val landed = pairs.filter { (source, destination) ->
            destination.exists() && !source.exists()
        }
        if (landed.isEmpty()) return null

        val items = landed.map { (source, destination) ->
            TrashItem(
                originalPath = source.absolutePath,
                name = destination.name,
                isDirectory = destination.isDirectory,
                // Размер и число файлов у перемещения не считаем: обход большого
                // каталога ради справочной цифры в журнале — лишняя работа.
                // Место корзины эти объекты всё равно не занимают.
                sizeBytes = if (destination.isFile) destination.length() else 0L,
                fileCount = if (destination.isFile) 1 else 0,
                currentPath = destination.absolutePath,
                storedInTrash = false
            )
        }

        val entry = TrashEntry(
            id = newEntryId(),
            at = System.currentTimeMillis(),
            items = items,
            totalBytes = 0L
        )

        val manifest = readManifestForWrite() ?: return null
        manifest.add(0, entry)
        if (!writeManifest(manifest)) return null
        return entry
    }

    /**
     * Сохраняет прежнее содержимое файла перед перезаписью (`write_file`).
     *
     * Копия делается ДО записи нового текста: если запись сорвётся на середине,
     * уцелевшая версия будет только здесь, поэтому журнал обязан быть записан
     * до того, как новое содержимое коснётся файла.
     *
     * Возвращает null, если версию сохранить не удалось: большие файлы
     * не копируются ([OVERWRITE_BACKUP_LIMIT_BYTES]), а объект остаётся
     * неоткатываемым. Неудачную запись журнала тоже не маскируем.
     */
    @Synchronized
    fun recordOverwrite(file: File): TrashEntry? {
        if (!file.isFile) return null
        if (file.length() > OVERWRITE_BACKUP_LIMIT_BYTES) return null

        val id = newEntryId()
        val entryRoot = File(File(root(), ITEMS_DIR), id)
        val slot = File(entryRoot, "0")
        if (!slot.mkdirs() && !slot.isDirectory) return null

        val copy = File(slot, file.name)
        try {
            file.inputStream().use { input ->
                copy.outputStream().use { output -> input.copyTo(output) }
            }
        } catch (e: Exception) {
            entryRoot.deleteRecursively()
            return null
        }

        val item = TrashItem(
            originalPath = file.absolutePath,
            name = file.name,
            isDirectory = false,
            sizeBytes = copy.length(),
            fileCount = 1,
            currentPath = copy.absolutePath,
            storedInTrash = true
        )
        val entry = TrashEntry(
            id = id,
            at = System.currentTimeMillis(),
            items = listOf(item),
            totalBytes = copy.length(),
            declaredKind = EntryKind.OVERWRITE
        )

        val manifest = readManifestForWrite()
        if (manifest == null) {
            entryRoot.deleteRecursively()
            return null
        }
        manifest.add(0, entry)
        if (!writeManifest(manifest)) {
            entryRoot.deleteRecursively()
            return null
        }
        return entry
    }

    // --- Откат ---

    /** Возвращает объекты записи на исходные места. */
    @Synchronized
    fun restore(entryId: String): RestoreOutcome {
        val manifest = readManifest()
        val entry = manifest.firstOrNull { it.id == entryId }
            ?: return RestoreOutcome(0, 0, emptyList())

        // Перезапись откатывается не переносом, а записью: файл никуда
        // не исчезал, на его месте — новый текст, и «вернуть» здесь значит
        // положить прежнюю версию обратно поверх текущей.
        if (entry.kind == EntryKind.OVERWRITE) {
            return restoreOverwrite(manifest, entry)
        }

        var restored = 0
        var failed = 0
        val renamedTo = mutableListOf<String>()
        val leftovers = mutableListOf<TrashItem>()

        entry.items.forEach { item ->
            val current = File(item.currentPath)
            if (!current.exists()) {
                failed++
                return@forEach
            }

            val original = File(item.originalPath)
            original.parentFile?.mkdirs()

            // Место могло быть занято, пока объект лежал в корзине или стоял
            // на новом месте: молча перезаписывать чужой файл нельзя, поэтому
            // даём новое имя.
            val target = if (original.exists()) nonConflicting(original) else original
            if (target != original) renamedTo += target.absolutePath

            if (moveFile(current, target)) {
                restored++
            } else {
                failed++
                leftovers += item
            }
        }

        // Запись убираем только когда в ней ничего не осталось; иначе она
        // продолжает висеть в журнале, и объект всё ещё можно вернуть.
        val rest = manifest.mapNotNull { candidate ->
            when {
                candidate.id != entryId -> candidate
                leftovers.isEmpty() -> null
                else -> candidate.copy(
                    items = leftovers,
                    totalBytes = leftovers.filter { it.storedInTrash }.sumOf { it.sizeBytes }
                )
            }
        }
        if (leftovers.isEmpty()) {
            File(File(root(), ITEMS_DIR), entryId).deleteRecursively()
        }
        writeManifest(rest)

        return RestoreOutcome(restored, failed, renamedTo)
    }

    /**
     * Откат перезаписи: прежнее содержимое пишется обратно поверх текущего.
     *
     * Имя файла не меняется и `_restored` не добавляется: откат перезаписи —
     * это возврат версии, а не возврат объекта, место которого могли занять.
     */
    private fun restoreOverwrite(
        manifest: MutableList<TrashEntry>,
        entry: TrashEntry
    ): RestoreOutcome {
        var restored = 0
        var failed = 0
        val leftovers = mutableListOf<TrashItem>()

        entry.items.forEach { item ->
            val stored = File(item.currentPath)
            val target = File(item.originalPath)
            val ok = try {
                if (!stored.exists()) {
                    false
                } else {
                    val parent = target.parentFile
                    parent?.mkdirs()
                    // Пишем во временный файл рядом и подменяем атомарно: при нехватке
                    // места или ошибке чтения целевой файл не будет обнулён на месте.
                    val tmp = File(
                        parent ?: root(),
                        ".${target.name}.runner_restore_${UUID.randomUUID().toString().take(8)}.tmp"
                    )
                    try {
                        stored.inputStream().use { input ->
                            tmp.outputStream().use { output -> input.copyTo(output) }
                        }
                        try {
                            java.nio.file.Files.move(
                                tmp.toPath(),
                                target.toPath(),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                                java.nio.file.StandardCopyOption.ATOMIC_MOVE
                            )
                        } catch (_: Exception) {
                            java.nio.file.Files.move(
                                tmp.toPath(),
                                target.toPath(),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING
                            )
                        }
                        true
                    } finally {
                        if (tmp.exists()) runCatching { tmp.delete() }
                    }
                }
            } catch (e: Exception) {
                false
            }
            if (ok) restored++ else {
                failed++
                leftovers += item
            }
        }

        // Запись убираем только когда всё вернулось; иначе остаток остаётся
        // в журнале и доступен повторным нажатием.
        val rest = manifest.mapNotNull { candidate ->
            when {
                candidate.id != entry.id -> candidate
                leftovers.isEmpty() -> null
                else -> candidate.copy(
                    items = leftovers,
                    totalBytes = leftovers.sumOf { it.sizeBytes }
                )
            }
        }
        if (leftovers.isEmpty()) {
            File(File(root(), ITEMS_DIR), entry.id).deleteRecursively()
        }
        writeManifest(rest)

        return RestoreOutcome(restored, failed, emptyList())
    }

    /** Откатывает все записи журнала. Возвращает число возвращённых объектов. */
    @Synchronized
    fun restoreAll(): RestoreOutcome {
        var restored = 0
        var failed = 0
        val renamedTo = mutableListOf<String>()
        list().forEach { entry ->
            val outcome = restore(entry.id)
            restored += outcome.restored
            failed += outcome.failed
            renamedTo += outcome.renamedTo
        }
        return RestoreOutcome(restored, failed, renamedTo)
    }

    // --- Очистка ---

    /**
     * Удаляет удалённое безвозвратно и стирает журнал целиком.
     *
     * Объекты перемещений не трогаются: они стоят на своих новых местах, и это
     * не мусор. Теряется только возможность откатить эти перемещения.
     * Возвращает освобождённые байты.
     */
    @Synchronized
    fun empty(): Long {
        val freed = totalBytes()
        File(root(), ITEMS_DIR).deleteRecursively()
        File(root(), MANIFEST).delete()
        File(root(), "$MANIFEST.tmp").delete()
        return freed
    }

    /**
     * Убирает записи старше [retentionDays] и подметает потерянные объекты.
     * Возвращает число убранных записей.
     *
     * У просроченного удаления объекты стираются с диска, у просроченного
     * перемещения — только запись: сам файл остаётся там, куда его положили.
     */
    @Synchronized
    fun purgeExpired(retentionDays: Int): Int {
        sweepOrphans()
        if (retentionDays <= 0) return 0

        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60L * 60L * 1000L
        val manifest = (readManifestState() as? ManifestRead.Ok)?.entries ?: return 0
        val expired = manifest.filter { it.at in 1L until cutoff }
        if (expired.isEmpty()) return 0

        expired.forEach { entry ->
            entry.items
                .filter { it.storedInTrash }
                .forEach { item -> File(item.currentPath).deleteRecursively() }
            File(File(root(), ITEMS_DIR), entry.id).deleteRecursively()
        }
        val expiredIds = expired.map { it.id }.toSet()
        writeManifest(manifest.filterNot { it.id in expiredIds })
        return expired.size
    }

    /**
     * Убирает ПУСТЫЕ каталоги в `items/`, которых нет в журнале.
     *
     * Непустые сироты не удаляем сознательно. Осиротеть каталог может, если
     * журнал потеряли (сброс данных приложения, ручное удаление manifest.json),
     * а имя файла внутри сохранилось — то есть данные ещё можно вытащить руками
     * через файловый менеджер. Молча стирать их ради экономии места нельзя:
     * весь смысл корзины в том, чтобы данные не пропадали.
     *
     * Нормальный путь появления сирот закрыт: при неудавшейся записи журнала
     * [moveToTrash] возвращает объекты на место сам.
     */
    @Synchronized
    fun sweepOrphans(): Int {
        val itemsDir = File(root(), ITEMS_DIR)
        val dirs = itemsDir.listFiles()?.filter { it.isDirectory } ?: return 0
        val manifestState = readManifestState() as? ManifestRead.Ok ?: return 0
        val known = manifestState.entries.map { it.id }.toSet()
        var removed = 0
        dirs.forEach { dir ->
            if (dir.name in known) return@forEach
            val leftovers = dir.walkTopDown().count { it.isFile }
            if (leftovers == 0) {
                dir.deleteRecursively()
                removed++
            }
        }
        return removed
    }

    // --- Маркеры в выводе инструмента ---

    fun markerLine(entryId: String, kind: EntryKind = EntryKind.DELETE): String = when (kind) {
        EntryKind.MOVE -> "$ID_PREFIX $entryId kind=$KIND_MOVE"
        EntryKind.OVERWRITE -> "$ID_PREFIX $entryId kind=$KIND_OVERWRITE"
        EntryKind.DELETE -> "$ID_PREFIX $entryId"
    }

    /** Запись, которую можно откатить, если маркер есть в выводе инструмента. */
    fun undoRefFromOutput(output: String?): UndoRef? {
        if (output.isNullOrBlank()) return null
        val match = MARKER_REGEX.find(output) ?: return null
        val id = match.groupValues[1]
        if (id.isEmpty()) return null
        val kind = when (match.groupValues[2]) {
            KIND_MOVE -> EntryKind.MOVE
            KIND_OVERWRITE -> EntryKind.OVERWRITE
            else -> EntryKind.DELETE
        }
        return UndoRef(entryId = id, kind = kind)
    }

    /** Только id записи. Нужен там, где вид операции неважен. */
    fun trashIdFromOutput(output: String?): String? = undoRefFromOutput(output)?.entryId

    /** Помечает запись откаченной: кнопка «Отменить» гаснет. */
    fun markRestored(output: String, entryId: String): String {
        // Только буквы, цифры и дефис: id генерируем мы, но подставлять
        // произвольную строку в регулярное выражение всё равно нельзя.
        val safe = entryId.filter { it.isLetterOrDigit() || it == '-' }
        if (safe.isEmpty()) return output
        return Regex("(?m)^trash_id:\\s*$safe.*$")
            .replace(output, "$RESTORED_PREFIX $safe")
    }

    /** Дата и время записи для списка журнала. */
    fun formatDate(millis: Long): String = try {
        SimpleDateFormat("d MMMM, HH:mm", Locale("ru")).format(Date(millis))
    } catch (e: Exception) {
        ""
    }

    // --- Внутреннее ---

    private fun newEntryId(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        // Случайный хвост нужен против совпадения в одну секунду: две операции
        // подряд дали бы одинаковый id, и вторая запись затёрла бы первую.
        val suffix = UUID.randomUUID().toString().substring(0, 6)
        return "$stamp-$suffix"
    }

    private enum class MoveOutcome {
        MOVED,
        COPY_FAILED,
        SOURCE_DELETE_PARTIAL
    }

    /** Сначала rename (быстро и атомарно в пределах тома), иначе копирование. */
    private fun moveFile(source: File, destination: File): Boolean =
        moveFileDetailed(source, destination) == MoveOutcome.MOVED

    private fun moveFileDetailed(source: File, destination: File): MoveOutcome {
        if (source.renameTo(destination)) return MoveOutcome.MOVED
        try {
            if (source.isDirectory) {
                if (!copyDirectory(source, destination)) {
                    destination.deleteRecursively()
                    return MoveOutcome.COPY_FAILED
                }
            } else {
                destination.parentFile?.mkdirs()
                source.inputStream().use { input ->
                    destination.outputStream().use { output -> input.copyTo(output) }
                }
            }
        } catch (_: Exception) {
            destination.deleteRecursively()
            return MoveOutcome.COPY_FAILED
        }
        return if (source.deleteRecursively()) {
            MoveOutcome.MOVED
        } else {
            MoveOutcome.SOURCE_DELETE_PARTIAL
        }
    }

    private fun copyDirectory(source: File, destination: File): Boolean {
        if (!destination.mkdirs() && !destination.isDirectory) return false
        val children = source.listFiles() ?: return false
        for (child in children) {
            val target = File(destination, child.name)
            if (child.isDirectory) {
                if (!copyDirectory(child, target)) return false
            } else {
                target.parentFile?.mkdirs()
                child.inputStream().use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        return true
    }

    /**
     * Свободное имя рядом с занятым. Суффикс латиницей: файл попадает в общую
     * память, а по ней потом ходит `run_shell_command`.
     */
    private fun nonConflicting(target: File): File {
        val parent = target.parentFile ?: return target
        val name = target.name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""

        var counter = 1
        var candidate = File(parent, "${base}_restored$extension")
        while (candidate.exists()) {
            candidate = File(parent, "${base}_restored_$counter$extension")
            counter++
        }
        return candidate
    }

    private fun sizeOf(file: File): Long = when {
        file.isFile -> file.length()
        file.isDirectory -> file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        else -> 0L
    }

    private fun fileCountOf(file: File): Int = when {
        file.isFile -> 1
        file.isDirectory -> file.walkTopDown().count { it.isFile }
        else -> 0
    }

    private sealed class ManifestRead {
        data class Ok(val entries: MutableList<TrashEntry>) : ManifestRead()
        data object Corrupt : ManifestRead()
        data object IoError : ManifestRead()
    }

    private fun readManifest(): MutableList<TrashEntry> =
        (readManifestState() as? ManifestRead.Ok)?.entries ?: mutableListOf()

    /**
     * Чтение журнала перед записью:
     * - при временной ошибке I/O возвращает null (вызывающий НЕ перезаписывает журнал);
     * - при повреждённом JSON сохраняет резервную копию `manifest.json.corrupt.*`,
     *   чтобы данные можно было восстановить вручную, и начинает чистый журнал.
     */
    private fun readManifestForWrite(): MutableList<TrashEntry>? = when (val state = readManifestState()) {
        is ManifestRead.Ok -> state.entries
        ManifestRead.IoError -> null
        ManifestRead.Corrupt -> {
            val file = File(root(), MANIFEST)
            if (file.isFile) {
                val backup = File(root(), "$MANIFEST.corrupt.${System.currentTimeMillis()}")
                runCatching { file.copyTo(backup, overwrite = false) }
            }
            mutableListOf()
        }
    }

    private fun readManifestState(): ManifestRead {
        val file = File(root(), MANIFEST)
        if (!file.exists()) return ManifestRead.Ok(mutableListOf())
        val rawText = try {
            file.readText()
        } catch (_: Exception) {
            return ManifestRead.IoError
        }
        return try {
            val array = JSONArray(rawText)
            val entries = (0 until array.length()).mapNotNull entryLoop@{ index ->
                val obj = array.optJSONObject(index) ?: return@entryLoop null
                val id = obj.optString("id", "").trim()
                if (id.isEmpty()) return@entryLoop null

                val rawItems = obj.optJSONArray("items") ?: JSONArray()
                val items = (0 until rawItems.length()).mapNotNull itemLoop@{ itemIndex ->
                    val itemObj = rawItems.optJSONObject(itemIndex) ?: return@itemLoop null
                    val originalPath = itemObj.optString("originalPath", "").trim()
                    if (originalPath.isEmpty()) return@itemLoop null

                    // currentPath появился, когда журнал научился хранить ещё и
                    // перемещения. Старые записи (и сборки, где поле называлось
                    // payloadPath) читаем по прежнему виду, чтобы уже лежащая
                    // корзина не осиротела после обновления.
                    val legacyPayload = itemObj.optString("payloadPath", "").trim()
                    val stored = itemObj.optBoolean("storedInTrash", legacyPayload.isNotEmpty())
                    val currentPath = itemObj.optString("currentPath", "").trim().ifEmpty {
                        if (legacyPayload.isEmpty()) "" else File(root(), legacyPayload).absolutePath
                    }
                    if (currentPath.isEmpty()) return@itemLoop null

                    TrashItem(
                        originalPath = originalPath,
                        name = itemObj.optString("name", File(originalPath).name),
                        isDirectory = itemObj.optBoolean("isDirectory", false),
                        sizeBytes = itemObj.optLong("sizeBytes", 0L),
                        fileCount = itemObj.optInt("fileCount", 1),
                        currentPath = currentPath,
                        storedInTrash = stored
                    )
                }
                if (items.isEmpty()) return@entryLoop null

                TrashEntry(
                    id = id,
                    // Раньше метка времени называлась deletedAt: запись тогда
                    // описывала только удаление.
                    at = obj.optLong("at", obj.optLong("deletedAt", 0L)),
                    items = items,
                    totalBytes = obj.optLong("totalBytes", 0L),
                    // Поле появилось вместе с перезаписью. Старые записи его
                    // не имеют — вид у них и так выводится из расположения.
                    declaredKind = when (obj.optString("op", "").lowercase()) {
                        "delete" -> EntryKind.DELETE
                        "move" -> EntryKind.MOVE
                        "overwrite" -> EntryKind.OVERWRITE
                        else -> null
                    }
                )
            }.toMutableList()
            ManifestRead.Ok(entries)
        } catch (_: Exception) {
            ManifestRead.Corrupt
        }
    }

    private fun writeManifest(entries: List<TrashEntry>): Boolean {
        val dir = root()
        if (!dir.exists() && !dir.mkdirs()) return false

        val array = JSONArray()
        entries.forEach { entry ->
            val items = JSONArray()
            entry.items.forEach { item ->
                items.put(
                    JSONObject().apply {
                        put("originalPath", item.originalPath)
                        put("name", item.name)
                        put("isDirectory", item.isDirectory)
                        put("sizeBytes", item.sizeBytes)
                        put("fileCount", item.fileCount)
                        put("currentPath", item.currentPath)
                        put("storedInTrash", item.storedInTrash)
                    }
                )
            }
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("at", entry.at)
                    put("totalBytes", entry.totalBytes)
                    entry.declaredKind?.let { put("op", it.name.lowercase()) }
                    put("items", items)
                }
            )
        }

        // Пишем через временный файл и переносим его атомарно: обрыв записи
        // не должен оставить журнал в состоянии, из которого нельзя прочитать
        // корзину. Раньше target сначала удалялся, и сбой rename оставлял
        // корзину без манифеста.
        return try {
            val tmp = File(dir, "$MANIFEST.tmp")
            tmp.writeText(array.toString())
            val target = File(dir, MANIFEST)
            try {
                java.nio.file.Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Exception) {
                // ATOMIC_MOVE поддерживается не всеми файловыми системами.
                java.nio.file.Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
