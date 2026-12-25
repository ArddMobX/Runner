package com.runner.app.data

import java.util.Locale

/**
 * Чистая (без Android-зависимостей) политика определения локальных и LAN-адресов
 * (Ollama, LM Studio, llama.cpp, Termux, домашний ПК по Wi-Fi или Tailscale).
 *
 * Для таких адресов:
 * - схема по умолчанию при вводе без префикса — `http://`, а не `https://`;
 * - API-ключ необязателен (провайдер считается готовым к работе с пустым ключом);
 * - «Щадящий режим» для бесплатных облачных API на них не накладывает лишних пауз.
 */
object LocalEndpointPolicy {

    /**
     * Проверяет, является ли [rawHost] (без порта, можно в скобках `[::1]`)
     * локальным loopback-адресом, mDNS-именем `.local` или приватным IPv4/IPv6 (LAN / Tailscale).
     */
    fun isLocalOrLanHost(rawHost: String): Boolean {
        val host = rawHost.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .trimEnd('.')
            .lowercase(Locale.ROOT)
        if (host.isEmpty()) return false

        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) {
            return true
        }
        if (host == "::1" || host == "0:0:0:0:0:0:0:1") {
            return true
        }
        // IPv6 link-local (fe80::/10) и unique local (fc00::/7)
        if (host.contains(':')) {
            if (host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) {
                return true
            }
            return false
        }

        val octets = parseIpv4(host) ?: return false
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 127 -> true                          // 127.0.0.0/8 loopback
            a == 10 -> true                           // 10.0.0.0/8 RFC 1918 + Android emulator 10.0.2.2
            a == 192 && b == 168 -> true              // 192.168.0.0/16 Wi-Fi LAN
            a == 172 && b in 16..31 -> true           // 172.16.0.0/12 Docker / LAN
            a == 169 && b == 254 -> true              // 169.254.0.0/16 link-local
            a == 100 && b in 64..127 -> true          // 100.64.0.0/10 Tailscale / CGNAT
            a == 0 && b == 0 && octets[2] == 0 && octets[3] == 0 -> true
            else -> false
        }
    }

    /** Проверяет, ведёт ли [rawUrl] на локальный или LAN-сервер. */
    fun isLocalOrLanUrl(rawUrl: String): Boolean {
        val host = extractHost(rawUrl)
        return host.isNotEmpty() && isLocalOrLanHost(host)
    }

    /**
     * Подбирает схему по умолчанию для адреса, введённого пользователем без `http://`/`https://`:
     * для localhost/LAN — `http://`, для публичных доменов — `https://`.
     */
    fun defaultSchemeFor(hostPort: String): String {
        val clean = hostPort.trim()
        val hostOnly = if (clean.startsWith('[')) {
            val closeIdx = clean.indexOf(']')
            if (closeIdx > 0) clean.substring(0, closeIdx + 1) else clean
        } else {
            clean.substringBefore(':')
        }
        return if (isLocalOrLanHost(hostOnly)) "http://" else "https://"
    }

    private fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3) return null
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            out[i] = v
        }
        return out
    }
}
