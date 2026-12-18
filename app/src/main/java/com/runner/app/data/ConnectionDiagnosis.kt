package com.runner.app.data

/**
 * Человеческое объяснение ошибки проверки соединения.
 *
 * Сырой HTTP-код полезен разработчику, но новичку он ничего не говорит.
 * Здесь код превращается в короткий вывод и следующее действие.
 */
data class ConnectionDiagnosis(
    val title: String,
    val detail: String,
    val vpnSuspected: Boolean = false
) {
    companion object {
        /**
         * Ищет HTTP-код в тексте только когда statusCode не задан явно, и не путает
         * его с задержкой ответа вроде «401 мс» / «404 ms».
         */
        private fun hasHttpCode(message: String, code: Int): Boolean =
            Regex("""(?<!\d)$code(?!\d|\s*мс\b|\s*ms\b)""", RegexOption.IGNORE_CASE)
                .containsMatchIn(message)

        fun of(result: ConnectionTestResult?): ConnectionDiagnosis? {
            if (result == null || result.isSuccess) return null
            val code = result.statusCode
            val message = result.message.lowercase()

            return when {
                code == 401 || (code == null && hasHttpCode(result.message, 401)) ->
                    ConnectionDiagnosis(
                        title = "Ключ не подошёл",
                        detail = "Проверьте, что ключ от этого провайдера и Base URL совпадает."
                    )
                code == 403 || (code == null && hasHttpCode(result.message, 403)) ->
                    ConnectionDiagnosis(
                        title = "Доступ ограничен",
                        detail = "Проверьте права ключа и баланс. Если провайдер блокирует регион, включите VPN.",
                        vpnSuspected = true
                    )
                code == 404 || code == 405 ||
                        (code == null && (hasHttpCode(result.message, 404) || hasHttpCode(result.message, 405))) ->
                    ConnectionDiagnosis(
                        title = "Неверный адрес API",
                        detail = "Проверьте Base URL. Обычно он заканчивается на /v1."
                    )
                code == 429 || (code == null && hasHttpCode(result.message, 429)) ->
                    ConnectionDiagnosis(
                        title = "Лимит запросов",
                        detail = "Подождите немного или выберите другую модель."
                    )
                code != null && code >= 500 ->
                    ConnectionDiagnosis(
                        title = "Провайдер недоступен",
                        detail = "Сервис временно не отвечает. Повторите проверку позже."
                    )
                "таймаут" in message || "timeout" in message ->
                    ConnectionDiagnosis(
                        title = "Нет ответа",
                        detail = "Проверьте интернет и VPN. Если сеть работает, проверьте адрес API.",
                        vpnSuspected = true
                    )
                "dns" in message || "хост не найден" in message ->
                    ConnectionDiagnosis(
                        title = "Хост не найден",
                        detail = "Проверьте Base URL и подключение к интернету."
                    )
                "ssl" in message || "сертификат" in message ->
                    ConnectionDiagnosis(
                        title = "Ошибка сертификата",
                        detail = "Проверьте системное время и соединение. Возможно, сеть подменяет трафик."
                    )
                !result.isReachable ->
                    ConnectionDiagnosis(
                        title = "Сеть недоступна",
                        detail = "Проверьте интернет и VPN.",
                        vpnSuspected = true
                    )
                else ->
                    ConnectionDiagnosis(
                        title = "Провайдер ответил ошибкой",
                        detail = "Проверьте ключ, модель и адрес API."
                    )
            }
        }
    }
}
