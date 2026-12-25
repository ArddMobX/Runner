package com.runner.app.util

object UrlSanitizer {

    /**
     * Очищает и нормализует Base URL:
     * - trim пробелов и невидимых Unicode-символов
     * - заменяет случайные обратные слэши на прямые
     * - удаляет висящие концевые слэши и обратные слэши (например "googleapis.com/\" -> "googleapis.com")
     * - добавляет "https://", если пользователь указал домен без схемы (например "api.openai.com/v1")
     */
    fun sanitizeBaseUrl(raw: String): String {
        var url = sanitizeHeaderValue(raw)
        if (url.isBlank()) return ""

        // Нормализация схемы: если ввели "http:\" или "https:\"
        url = url.replace("http:\\", "http://", ignoreCase = true)
        url = url.replace("https:\\", "https://", ignoreCase = true)
        url = url.replace("http:/", "http://", ignoreCase = true)
        url = url.replace("https:/", "https://", ignoreCase = true)

        // Замена оставшихся обратных слэшей на прямые
        url = url.replace('\\', '/')

        // Удаление лишних повторяющихся слэшей в пути (сохраняя http://)
        val schemePrefix = when {
            url.startsWith("https://", ignoreCase = true) -> "https://"
            url.startsWith("http://", ignoreCase = true) -> "http://"
            else -> ""
        }
        val remainder = if (schemePrefix.isNotEmpty()) url.substring(schemePrefix.length) else url
        val cleanedRemainder = remainder.split('/').filter { it.isNotEmpty() }.joinToString("/")
        if (cleanedRemainder.isEmpty()) return ""

        val result = if (schemePrefix.isNotEmpty()) {
            "$schemePrefix$cleanedRemainder"
        } else if (!cleanedRemainder.contains("://")) {
            val hostPart = cleanedRemainder.substringBefore('/')
            val hostOnly = if (hostPart.startsWith('[')) {
                val closeIdx = hostPart.indexOf(']')
                if (closeIdx > 0) hostPart.substring(0, closeIdx + 1) else hostPart
            } else {
                hostPart.substringBefore(':')
            }
            if (hostPart.contains('.') || com.runner.app.data.LocalEndpointPolicy.isLocalOrLanHost(hostOnly)) {
                val defaultScheme = com.runner.app.data.LocalEndpointPolicy.defaultSchemeFor(hostPart)
                "$defaultScheme$cleanedRemainder"
            } else {
                cleanedRemainder
            }
        } else {
            cleanedRemainder
        }

        return result.trimEnd('/')
    }

    /**
     * Убирает невидимые Unicode-символы (BOM, zero-width, NBSP) и крайние пробелы
     * из значений HTTP-заголовков и API-ключей, часто попадающие при вставке из браузера/чата.
     */
    fun sanitizeHeaderValue(raw: String): String = raw
        .replace("\uFEFF", "")
        .replace("\u200B", "")
        .replace("\u200C", "")
        .replace("\u200D", "")
        .replace("\u00A0", " ")
        .trim()
}
