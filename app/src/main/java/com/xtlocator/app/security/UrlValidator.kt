package com.xtlocator.app.security

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Strict URL intake for the in-app browser.
 *
 * Deliberately refuses anything except http/https, refuses embedded credentials,
 * and never accepts javascript:, file:, content:, intent: or data: URLs.
 */
object UrlValidator {

    data class Result(
        val url: String = "",
        val host: String = "",
        val isLocal: Boolean = false,
        val isCleartext: Boolean = false,
        val error: String? = null
    ) {
        val valid: Boolean get() = error == null
    }

    fun normalize(rawInput: String): Result {
        val input = rawInput.trim()
        if (input.isEmpty()) return Result(error = "Enter a URL")
        if (input.length > 4096) return Result(error = "URL is too long")
        if (input.any { it.isWhitespace() || it.code < 0x20 }) {
            return Result(error = "URL contains spaces or control characters")
        }

        val withScheme = when {
            input.startsWith("//") -> "https:$input"
            hasScheme(input) -> input
            input.startsWith("localhost", ignoreCase = true) ||
                input.startsWith("127.") ||
                input.startsWith("10.") ||
                input.startsWith("192.168.") ||
                input.startsWith("172.") ||
                input.startsWith("[::1]") -> "http://$input"
            else -> "https://$input"
        }

        val uri: URI = try {
            URI(withScheme)
        } catch (e: URISyntaxException) {
            return Result(error = "That does not look like a valid URL")
        }

        val scheme = uri.scheme?.lowercase(Locale.US) ?: return Result(error = "Missing URL scheme")
        if (scheme != "http" && scheme != "https") {
            return Result(error = "Only http and https URLs are allowed")
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return Result(error = "Credentials embedded in a URL are not allowed")
        }
        val host = uri.host?.lowercase(Locale.US)
        if (host.isNullOrBlank()) return Result(error = "Missing host name")

        val port = uri.port
        if (port != -1 && (port < 1 || port > 65535)) {
            return Result(error = "Port must be between 1 and 65535")
        }

        val local = isLocalHost(host)
        val cleartext = scheme == "http"

        val normalized = buildString {
            append(scheme).append("://").append(uri.host)
            if (port != -1) append(':').append(port)
            append(uri.rawPath ?: "")
            uri.rawQuery?.let { append('?').append(it) }
            uri.rawFragment?.let { append('#').append(it) }
        }

        return Result(
            url = normalized,
            host = host,
            isLocal = local,
            isCleartext = cleartext
        )
    }

    fun isLocalHost(host: String): Boolean {
        val h = host.lowercase(Locale.US).trim('[', ']')
        if (h == "localhost" || h == "::1" || h == "0.0.0.0") return true
        if (h == "10.0.2.2") return true
        if (h.endsWith(".local") || h.endsWith(".test") || h.endsWith(".localhost")) return true
        if (h.startsWith("127.")) return true
        if (h.startsWith("10.")) return true
        if (h.startsWith("192.168.")) return true
        if (h.startsWith("172.")) {
            val second = h.split('.').getOrNull(1)?.toIntOrNull() ?: return false
            return second in 16..31
        }
        return false
    }

    private fun hasScheme(input: String): Boolean {
        val colon = input.indexOf(':')
        if (colon <= 0) return false
        val schemePart = input.substring(0, colon)
        if (!schemePart[0].isLetter()) return false
        return schemePart.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' } &&
            input.startsWith("://", colon)
    }
}
