package com.zhmushan.vicu.core.model

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure-JVM deep link router aligned with upstream `Shared/LiveActivities/VicuDeepLink.swift`.
 *
 * `vicu://order/<id>` opens order detail; `vicu://order/<id>?action=cancel` additionally arms
 * the in-app cancellation confirmation sheet (never cancels without explicit user confirmation).
 */
sealed interface VicuDeepLinkDestination {
    data class OrderDetail(
        val orderId: String,
        val symbol: String? = null,
        val armsCancellation: Boolean = false,
    ) : VicuDeepLinkDestination
}

object VicuDeepLink {
    const val SCHEME = "vicu"

    fun orderUri(
        orderId: String,
        symbol: String? = null,
        armsCancellation: Boolean = false,
    ): String? {
        val cleanId = orderId.trim()
        if (cleanId.isEmpty()) return null

        val encodedId = encodeSegment(cleanId)
        val params = buildList {
            symbol?.trim()?.takeIf { it.isNotEmpty() }?.let { sym ->
                add("symbol=${encodeQueryComponent(sym)}")
            }
            if (armsCancellation) {
                add("action=cancel")
            }
        }
        val querySuffix = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        return "$SCHEME://order/$encodedId$querySuffix"
    }

    fun parse(uriString: String?): VicuDeepLinkDestination? {
        val raw = uriString?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (!uri.scheme.equals(SCHEME, ignoreCase = true)) return null
        if (!uri.host.equals("order", ignoreCase = true)) return null

        val orderId = uri.path
            ?.trim('/')
            ?.takeIf { it.isNotEmpty() }
            ?: return null

        val queryMap = parseQuery(uri.rawQuery)
        val symbol = queryMap["symbol"]?.takeIf { it.isNotEmpty() }
        val armsCancellation = queryMap["action"]?.equals("cancel", ignoreCase = true) == true

        return VicuDeepLinkDestination.OrderDetail(
            orderId = orderId,
            symbol = symbol,
            armsCancellation = armsCancellation,
        )
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val key = decodeComponent(if (idx >= 0) pair.substring(0, idx) else pair)
            val value = if (idx >= 0) decodeComponent(pair.substring(idx + 1)) else ""
            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun encodeQueryComponent(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun decodeComponent(value: String): String =
        runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
}
