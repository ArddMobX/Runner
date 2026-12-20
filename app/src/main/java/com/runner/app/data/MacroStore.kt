package com.runner.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * Локальное хранилище записанных UI-макросов (`filesDir/macros/ui_macros.json`).
 * Пишет атомарно через временный файл, чтобы сбой питания не повредил список макросов.
 */
class MacroStore(context: Context) {

    private val storageDir = File(context.applicationContext.filesDir, "macros")
    private val storageFile = File(storageDir, "ui_macros.json")
    private val lock = Any()

    private val _macros = MutableStateFlow<List<UiMacro>>(emptyList())
    val macros: StateFlow<List<UiMacro>> = _macros.asStateFlow()

    init {
        _macros.value = loadFromDisk()
    }

    fun all(): List<UiMacro> = _macros.value

    fun findById(id: String): UiMacro? = _macros.value.firstOrNull { it.id == id }

    fun findByCommandOrName(query: String): UiMacro? {
        val clean = query.trim().removePrefix("/").lowercase(Locale.ROOT)
        if (clean.isEmpty()) return null
        val list = _macros.value
        return list.firstOrNull { it.commandName.equals(clean, ignoreCase = true) }
            ?: list.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            ?: list.firstOrNull { it.commandName.startsWith(clean, ignoreCase = true) }
            ?: list.firstOrNull { it.name.contains(clean, ignoreCase = true) }
    }

    fun save(macro: UiMacro): UiMacro = synchronized(lock) {
        val current = _macros.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == macro.id }
        val otherSlugs = current
            .filter { it.id != macro.id }
            .map { it.commandName }
            .toSet()
        val normalized = macro.copy(
            name = macro.name.trim().ifBlank { macro.commandName },
            commandName = MacroParamResolver.uniqueSlug(macro.commandName.ifBlank { macro.name }, otherSlugs)
        )
        if (existingIdx >= 0) {
            current[existingIdx] = normalized
        } else {
            current.add(0, normalized)
        }
        persistLocked(current)
        _macros.value = current.toList()
        normalized
    }

    fun delete(id: String): Boolean = synchronized(lock) {
        val current = _macros.value
        val updated = current.filterNot { it.id == id }
        if (updated.size == current.size) return@synchronized false
        persistLocked(updated)
        _macros.value = updated
        true
    }

    fun recordRun(id: String, nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        val updated = _macros.value.map { macro ->
            if (macro.id == id) {
                macro.copy(lastRunAt = nowMs, runCount = macro.runCount + 1)
            } else {
                macro
            }
        }
        persistLocked(updated)
        _macros.value = updated
    }

    private fun loadFromDisk(): List<UiMacro> = synchronized(lock) {
        if (!storageFile.exists()) return@synchronized emptyList()
        runCatching {
            val raw = storageFile.readText(Charsets.UTF_8)
            MacroJsonCodec.decodeList(raw)
        }.getOrDefault(emptyList())
    }

    private fun persistLocked(list: List<UiMacro>) {
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            val tmp = File(storageDir, "ui_macros.json.tmp")
            tmp.writeText(MacroJsonCodec.encodeList(list), Charsets.UTF_8)
            if (storageFile.exists()) {
                storageFile.delete()
            }
            if (!tmp.renameTo(storageFile)) {
                storageFile.writeText(MacroJsonCodec.encodeList(list), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
