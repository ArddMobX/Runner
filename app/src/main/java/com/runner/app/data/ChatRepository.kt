package com.runner.app.data

import android.database.sqlite.SQLiteBlobTooBigException
import com.runner.app.data.db.ChatDao
import com.runner.app.data.db.CustomCommandEntity
import com.runner.app.data.db.MessageEntity
import com.runner.app.data.db.MessageMatch
import com.runner.app.data.db.SessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Репозиторий истории чатов. Всё, что знает ViewModel о хранении, — этот класс.
 */
class ChatRepository(private val dao: ChatDao) {

    fun observeSessions(query: String = ""): Flow<List<SessionEntity>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return dao.observeSessions()
        if (trimmed.all { it.code < 128 }) {
            return dao.searchSessionsFullText(escapeLike(trimmed))
        }
        // Для кириллицы и прочего не-ASCII SQLite LIKE регистрозависим:
        // фильтруем лёгкий список сессий и совпадения сообщений в Kotlin с ignoreCase = true.
        return dao.observeSessions().map { allSessions ->
            val matchedSessionIds = findMessageMatches(trimmed)
                .mapTo(HashSet()) { it.sessionId }
            allSessions.filter { session ->
                session.title.contains(trimmed, ignoreCase = true) ||
                        session.id in matchedSessionIds
            }
        }
    }

    /** Совпадения внутри сообщений — для сниппетов в списке чатов. */
    suspend fun findMessageMatches(query: String): List<MessageMatch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.all { it.code < 128 }) {
            return dao.findMessageMatches(escapeLike(trimmed))
        }
        val lower = trimmed.lowercase(Locale.getDefault())
        val upper = trimmed.uppercase(Locale.getDefault())
        val title = lower.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
        val sqlMatches = dao.findMessageMatchesCaseVariants(
            qLower = escapeLike(lower),
            qTitle = escapeLike(title),
            qUpper = escapeLike(upper)
        )
        val recentMatches = dao.loadRecentMessagesForSearch()
            .filter { it.content.contains(trimmed, ignoreCase = true) }
        val seen = LinkedHashMap<Pair<String, Long>, MessageMatch>()
        for (match in recentMatches + sqlMatches) {
            seen.putIfAbsent(match.sessionId to match.createdAt, match)
            if (seen.size >= 400) break
        }
        return seen.values.sortedByDescending { it.createdAt }
    }

    /** Все локальные пути изображений, используемых в сохранённых чатах. */
    suspend fun loadAllReferencedImagePaths(): Set<String> =
        runCatching { dao.loadAllReferencedImageUris() }
            .getOrDefault(emptyList())
            .asSequence()
            .flatMap { raw -> raw.split(',').asSequence() }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    suspend fun loadMessages(sessionId: String): List<MessageEntity> = dao.loadMessages(sessionId)

    suspend fun getSession(sessionId: String): SessionEntity? = try {
        dao.getSession(sessionId)
    } catch (_: SQLiteBlobTooBigException) {
        // Если у старой сессии contextJson превысил лимит CursorWindow (~2 МБ),
        // открываем метаданные с пустым контекстом, чтобы чат не ронял приложение.
        dao.getSessionMetadata(sessionId)?.copy(contextJson = "")
    }

    suspend fun updateContext(sessionId: String, contextJson: String) {
        dao.updateContext(sessionId, contextJson)
    }

    suspend fun getRecentEmptySession(): SessionEntity? = dao.getRecentEmptySession()

    suspend fun createSession(title: String = NEW_CHAT_TITLE): SessionEntity {
        val now = System.currentTimeMillis()
        val session = SessionEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now
        )
        dao.insertSession(session)
        return session
    }

    suspend fun saveMessage(message: MessageEntity) {
        dao.insertMessageAndTouchSession(message, System.currentTimeMillis())
    }

    suspend fun renameSession(sessionId: String, title: String) {
        dao.updateSessionTitle(sessionId, title.take(MAX_TITLE_LENGTH), System.currentTimeMillis())
    }

    suspend fun setSessionPinned(sessionId: String, pinned: Boolean) {
        dao.setSessionPinned(sessionId, pinned)
    }

    suspend fun updateSessionModel(sessionId: String, model: String) {
        dao.updateLastModel(sessionId, model)
    }

    suspend fun updateCompactSummary(sessionId: String, summary: String?) {
        dao.updateCompactSummary(sessionId, summary)
    }

    suspend fun deleteSession(sessionId: String) {
        // Вместе с чатом убираем его картинки и файлы из кэша: иначе они остаются
        // навсегда, хотя в истории на них уже никто не ссылается. Удаляем
        // только файлы из собственных каталогов chat_images / chat_files.
        // Читаем только лёгкие колонки и оборачиваем в runCatching, чтобы даже
        // переполненную CursorWindow-строку всё равно можно было удалить.
        runCatching { dao.loadMessageMediaPaths(sessionId) }
            .getOrDefault(emptyList())
            .forEach { media ->
                media.imageUris
                    ?.split(',')
                    ?.map { it.trim() }
                    ?.filter { it.contains("/chat_images/") }
                    ?.forEach { path -> runCatching { File(path).delete() } }
                attachmentPaths(media.attachmentsJson)
                    .filter { it.contains("/chat_files/") }
                    .forEach { path -> runCatching { File(path).delete() } }
            }
        dao.deleteSessionCascade(sessionId)
    }

    /** Убирает всё, что появилось в сессии после указанного момента. */
    suspend fun deleteMessagesAfter(sessionId: String, timestamp: Long) {
        dao.deleteMessagesAfter(sessionId, timestamp)
    }

    // --- Свои команды ---

    fun observeCustomCommands(): Flow<List<CustomCommandEntity>> =
        dao.observeCustomCommands()

    suspend fun getCustomCommand(id: String): CustomCommandEntity? =
        dao.getCustomCommand(id)

    suspend fun customCommandNameTaken(name: String, excludeId: String? = null): Boolean =
        dao.countCustomCommands(name, excludeId.orEmpty()) > 0

    suspend fun saveCustomCommand(command: CustomCommandEntity) {
        dao.upsertCustomCommand(command)
    }

    suspend fun deleteCustomCommand(id: String) {
        dao.deleteCustomCommand(id)
    }

    /**
     * Копия чата для /fork: сообщения, контекст и модель.
     *
     * Картинки из chat_images и вложения из chat_files копируются на диск:
     * иначе удаление одной ветки снесло бы файлы, на которые ссылается вторая.
     */
    suspend fun forkSession(
        sessionId: String,
        upToTimestamp: Long? = null,
        customContextJson: String? = null
    ): SessionEntity? {
        val original = getSession(sessionId) ?: return null
        val allMessages = dao.loadMessages(sessionId)
        val originalMessages = if (upToTimestamp != null) {
            allMessages.filter { it.createdAt <= upToTimestamp }
        } else {
            allMessages
        }
        val now = System.currentTimeMillis()
        val prefix = "Ветка: "
        val originalTitle = original.title.ifBlank { NEW_CHAT_TITLE }
        val title = prefix + originalTitle.take(
            (MAX_TITLE_LENGTH - prefix.length).coerceAtLeast(1)
        )
        val forked = SessionEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now,
            isPinned = false,
            contextJson = customContextJson ?: original.contextJson,
            lastModel = original.lastModel,
            compactSummary = original.compactSummary
        )
        val createdFiles = mutableListOf<File>()
        val forkedMessages = try {
            originalMessages.map { message ->
                message.copy(
                    id = UUID.randomUUID().toString(),
                    sessionId = forked.id,
                    imageUris = forkImageUris(message.imageUris, createdFiles),
                    attachmentsJson = forkAttachmentsJson(message.attachmentsJson, createdFiles)
                )
            }
        } catch (e: Exception) {
            createdFiles.forEach { file -> runCatching { file.delete() } }
            throw e
        }
        try {
            dao.insertForkedSession(forked, forkedMessages)
        } catch (e: Exception) {
            // Транзакция Room откатится сама; убираем только скопированные файлы на диске.
            createdFiles.forEach { file -> runCatching { file.delete() } }
            throw e
        }
        return forked
    }

    private fun forkImageUris(raw: String?, createdFiles: MutableList<File>): String? {
        if (raw.isNullOrBlank()) return null
        val paths = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (paths.isEmpty()) return null
        return paths.map { path ->
            val copied = forkFile(path, "/chat_images/")
            if (copied != null) {
                createdFiles += File(copied)
                copied
            } else {
                path
            }
        }.joinToString(",")
    }

    /**
     * Вложения лежат JSON-массивом. Парсим именно через JSONArray, а не сырым regex:
     * Android org.json экранирует `/` как `\/`, и regex не находил `/chat_files/`.
     */
    private fun forkAttachmentsJson(raw: String?, createdFiles: MutableList<File>): String? {
        if (raw.isNullOrBlank()) return null
        return try {
            val array = JSONArray(raw)
            var modified = false
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val path = item.optString("path").trim()
                if (path.isEmpty()) continue
                val copied = forkFile(path, "/chat_files/") ?: continue
                createdFiles += File(copied)
                item.put("path", copied)
                modified = true
            }
            if (modified) array.toString() else raw
        } catch (_: Exception) {
            raw
        }
    }

    private fun forkFile(path: String, marker: String): String? {
        if (!path.contains(marker)) return null
        val source = File(path)
        if (!source.isFile) return null
        return try {
            val parent = source.parentFile ?: return null
            val extension = source.extension
                .takeIf { it.isNotBlank() }
                ?.let { ".$it" }
                .orEmpty()
            val copy = File(
                parent,
                "${source.nameWithoutExtension}_fork_${UUID.randomUUID().toString().take(8)}$extension"
            )
            source.copyTo(copy, overwrite = false)
            copy.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val NEW_CHAT_TITLE = "Новый чат"
        const val MAX_TITLE_LENGTH = 60

        /**
         * Извлекает пути вложений из JSON-массива через org.json, корректно
         * разэкранируя `\/` (Android JSONObject.toString() всегда экранирует слэши).
         */
        internal fun attachmentPaths(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { index ->
                    val path = array.optJSONObject(index)?.optString("path")?.trim().orEmpty()
                    path.takeIf { it.isNotEmpty() }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        /**
         * Экранирует спецсимволы LIKE. Запросы в ChatDao объявлены с
         * `ESCAPE '\'`, поэтому символы `%` и `_` из поисковой строки должны
         * приходить уже с обратным слешем. Порядок замен важен: сначала
         * экранируется сам обратный слеш, иначе он заэкранирует экранирующие.
         */
        fun escapeLike(raw: String): String = raw
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
    }
}
