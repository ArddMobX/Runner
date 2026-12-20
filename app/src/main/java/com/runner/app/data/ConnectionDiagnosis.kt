package com.runner.app.data

import com.runner.app.util.tr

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
        fun of(result: ConnectionTestResult?): ConnectionDiagnosis? {
            if (result == null || result.isSuccess) return null
            val code = result.statusCode
            val message = result.message.lowercase()

            // Если HTTP-код получен от сервера, классифицируем строго по нему —
            // иначе цифры задержки вроде «404 мс» при HTTP 503 ложно давали 404.
            if (code != null) {
                return when {
                    code == 401 ->
                        ConnectionDiagnosis(
                            title = tr("Ключ не подошёл", "Invalid API key"),
                            detail = tr(
                                "Проверьте, что ключ от этого провайдера и Base URL совпадает.",
                                "Verify the key belongs to this provider and matches the Base URL."
                            )
                        )
                    code == 402 ->
                        ConnectionDiagnosis(
                            title = tr("Недостаточно средств", "Insufficient balance"),
                            detail = tr(
                                "Пополните баланс аккаунта у провайдера или выберите бесплатную модель.",
                                "Top up your provider account balance or choose a free model."
                            )
                        )
                    code == 403 ->
                        ConnectionDiagnosis(
                            title = tr("Доступ ограничен", "Access restricted"),
                            detail = tr(
                                "Проверьте права ключа и баланс. Если провайдер блокирует регион, включите VPN.",
                                "Check key permissions and balance. If your region is restricted, try a VPN."
                            ),
                            vpnSuspected = true
                        )
                    code == 404 || code == 405 ->
                        ConnectionDiagnosis(
                            title = tr("Неверный адрес API", "Invalid API URL"),
                            detail = tr(
                                "Проверьте Base URL. Обычно он заканчивается на /v1.",
                                "Check the Base URL. It usually ends with /v1."
                            )
                        )
                    code == 429 ->
                        ConnectionDiagnosis(
                            title = tr("Лимит запросов", "Rate limit reached"),
                            detail = tr(
                                "Подождите немного или выберите другую модель.",
                                "Wait a moment or switch to another model."
                            )
                        )
                    code == 451 ->
                        ConnectionDiagnosis(
                            title = tr("Доступ ограничен по региону", "Region restricted"),
                            detail = tr(
                                "Провайдер блокирует запросы из вашего региона. Включите VPN или используйте прокси.",
                                "This provider blocks requests from your region. Enable a VPN or use a proxy."
                            ),
                            vpnSuspected = true
                        )
                    code >= 500 ->
                        ConnectionDiagnosis(
                            title = tr("Провайдер недоступен", "Provider unavailable"),
                            detail = tr(
                                "Сервис временно не отвечает. Повторите проверку позже.",
                                "The service is temporarily down. Try again later."
                            )
                        )
                    else ->
                        ConnectionDiagnosis(
                            title = tr("Провайдер ответил ошибкой", "Provider returned an error"),
                            detail = tr(
                                "Проверьте ключ, модель и адрес API.",
                                "Check your API key, model, and Base URL."
                            )
                        )
                }
            }

            return when {
                "некорректный адрес" in message || "адрес не указан" in message || "заголовк" in message ||
                        "invalid url" in message || "url is empty" in message || "headers" in message ->
                    ConnectionDiagnosis(
                        title = tr("Неверный адрес или заголовки", "Invalid URL or headers"),
                        detail = tr(
                            "Проверьте формат Base URL (должен начинаться с https://) и кастомные заголовки.",
                            "Check the Base URL format (must start with https://) and custom headers."
                        )
                    )
                "таймаут" in message || "timeout" in message ->
                    ConnectionDiagnosis(
                        title = tr("Нет ответа", "No response"),
                        detail = tr(
                            "Проверьте интернет и VPN. Если сеть работает, проверьте адрес API.",
                            "Check your internet connection and VPN. If you're online, verify the API URL."
                        ),
                        vpnSuspected = true
                    )
                "dns" in message || "хост не найден" in message || "host not found" in message ->
                    ConnectionDiagnosis(
                        title = tr("Хост не найден", "Host not found"),
                        detail = tr(
                            "Проверьте Base URL и подключение к интернету.",
                            "Check the Base URL and your internet connection."
                        )
                    )
                "ssl" in message || "сертификат" in message || "certificate" in message ->
                    ConnectionDiagnosis(
                        title = tr("Ошибка сертификата", "Certificate error"),
                        detail = tr(
                            "Проверьте системное время и соединение. Возможно, сеть подменяет трафик.",
                            "Check your device clock and connection. Your network may be intercepting traffic."
                        )
                    )
                !result.isReachable ->
                    ConnectionDiagnosis(
                        title = tr("Сеть недоступна", "Network unreachable"),
                        detail = tr(
                            "Проверьте интернет и VPN.",
                            "Check your internet connection and VPN."
                        ),
                        vpnSuspected = true
                    )
                else ->
                    ConnectionDiagnosis(
                        title = tr("Провайдер ответил ошибкой", "Provider returned an error"),
                        detail = tr(
                            "Проверьте ключ, модель и адрес API.",
                            "Check your API key, model, and Base URL."
                        )
                    )
            }
        }
    }
}
