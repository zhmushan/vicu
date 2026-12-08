package com.zhmushan.vicu.core.network.signing

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

enum class VicuAuthErrorReason(val rawValue: String) {
    SIGNATURE_MISSING("SIGNATURE_MISSING"),
    SIGNATURE_INVALID("SIGNATURE_INVALID"),
    CLOCK_SKEW("CLOCK_SKEW"),
    NONCE_REPLAYED("NONCE_REPLAYED"),
    DEVICE_BINDING_REQUIRED("DEVICE_BINDING_REQUIRED"),
    SESSION_ENDED("SESSION_ENDED"),
    SIGNATURE_CHECK_UNAVAILABLE("SIGNATURE_CHECK_UNAVAILABLE"),
    ;

    val requiresReauthentication: Boolean
        get() = this == DEVICE_BINDING_REQUIRED || this == SESSION_ENDED

    val canRetryWithFreshSignature: Boolean
        get() = this == CLOCK_SKEW || this == NONCE_REPLAYED

    companion object {
        fun fromRaw(raw: String?): VicuAuthErrorReason? =
            entries.firstOrNull { it.rawValue == raw }
    }
}

enum class VicuTradingErrorReason(val rawValue: String) {
    BROKER_OAUTH_REQUIRED("BROKER_OAUTH_REQUIRED"),
    BROKER_OAUTH_EXPIRED("BROKER_OAUTH_EXPIRED"),
    BROKER_REJECTED("BROKER_REJECTED"),
    BROKER_OUTCOME_UNKNOWN("BROKER_OUTCOME_UNKNOWN"),
    ;

    val requiresOAuthReconnect: Boolean
        get() = this == BROKER_OAUTH_REQUIRED || this == BROKER_OAUTH_EXPIRED

    companion object {
        fun fromRaw(raw: String?): VicuTradingErrorReason? =
            entries.firstOrNull { it.rawValue == raw }
    }
}

data class VicuErrorInfo(
    val reason: String,
    val domain: String,
    val metadata: Map<String, String> = emptyMap(),
) {
    val authReason: VicuAuthErrorReason?
        get() = if (domain == ERROR_DOMAIN) VicuAuthErrorReason.fromRaw(reason) else null

    val tradingReason: VicuTradingErrorReason?
        get() = if (domain == ERROR_DOMAIN) VicuTradingErrorReason.fromRaw(reason) else null

    companion object {
        const val ERROR_DOMAIN = "vicu.trading"
        const val ERROR_INFO_TYPE = "google.rpc.ErrorInfo"
        const val SERVER_TIME_METADATA_KEY = "server_time"
    }
}

data class VicuConnectErrorEnvelope(
    val code: String?,
    val message: String?,
    val errorInfo: VicuErrorInfo?,
)

data class VicuAuthErrorInfo(
    val reason: VicuAuthErrorReason,
    val metadata: Map<String, String> = emptyMap(),
) {
    val serverTime: Long?
        get() = metadata[VicuErrorInfo.SERVER_TIME_METADATA_KEY]?.toLongOrNull()

    val requiresReauthentication: Boolean
        get() = reason.requiresReauthentication

    val canRetryWithFreshSignature: Boolean
        get() = reason.canRetryWithFreshSignature
}

/**
 * Parses `google.rpc.ErrorInfo` from ConnectRPC JSON errors (protobuf `value` or `debug`),
 * raw protobuf `ErrorInfo` bytes, and WebSocket upgrade JSON error payloads.
 */
object VicuAuthErrorParser {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class ConnectErrorResponse(
        val code: String? = null,
        val message: String? = null,
        val details: List<Detail>? = null,
    ) {
        @Serializable
        data class Detail(
            val type: String = "",
            val value: String? = null,
            val debug: DebugInfo? = null,
        ) {
            @Serializable
            data class DebugInfo(
                val reason: String? = null,
                val domain: String? = null,
                val metadata: Map<String, String>? = null,
            )
        }
    }

    @Serializable
    private data class WebSocketErrorResponse(
        val error: String? = null,
        val reason: String? = null,
        val metadata: Map<String, String>? = null,
    )

    fun parseConnectErrorEnvelope(data: ByteArray): VicuConnectErrorEnvelope? {
        if (data.isEmpty()) return null
        val text = data.toString(Charsets.UTF_8)

        runCatching { json.decodeFromString<ConnectErrorResponse>(text) }.getOrNull()?.let { connect ->
            if (connect.code != null || connect.message != null || connect.details != null) {
                var matched: VicuErrorInfo? = null
                for (detail in connect.details.orEmpty()) {
                    val isErrorInfo = detail.type == VicuErrorInfo.ERROR_INFO_TYPE ||
                        detail.type == "type.googleapis.com/${VicuErrorInfo.ERROR_INFO_TYPE}"
                    if (!isErrorInfo) continue

                    val decodedProto = detail.value
                        ?.let(::decodeBase64Flexible)
                        ?.let(::decodeRawProtobufErrorInfo)
                    if (decodedProto != null && decodedProto.domain == VicuErrorInfo.ERROR_DOMAIN) {
                        matched = decodedProto
                        break
                    }

                    val debug = detail.debug
                    if (debug != null &&
                        debug.domain == VicuErrorInfo.ERROR_DOMAIN &&
                        !debug.reason.isNullOrEmpty()
                    ) {
                        matched = VicuErrorInfo(
                            reason = debug.reason,
                            domain = debug.domain,
                            metadata = debug.metadata.orEmpty(),
                        )
                        break
                    }
                }
                return VicuConnectErrorEnvelope(
                    code = connect.code,
                    message = connect.message,
                    errorInfo = matched,
                )
            }
        }

        runCatching { json.decodeFromString<WebSocketErrorResponse>(text) }.getOrNull()?.let { ws ->
            if (ws.error != null || ws.reason != null) {
                val info = if (!ws.reason.isNullOrEmpty()) {
                    VicuErrorInfo(
                        reason = ws.reason,
                        domain = VicuErrorInfo.ERROR_DOMAIN,
                        metadata = ws.metadata.orEmpty(),
                    )
                } else {
                    null
                }
                return VicuConnectErrorEnvelope(
                    code = null,
                    message = ws.error,
                    errorInfo = info,
                )
            }
        }

        return null
    }

    fun parseHttpResponseBody(data: ByteArray): VicuAuthErrorInfo? {
        val envelope = parseConnectErrorEnvelope(data) ?: return null
        val info = envelope.errorInfo ?: return null
        val reason = info.authReason ?: return null
        return VicuAuthErrorInfo(reason = reason, metadata = info.metadata)
    }

    fun parseTradingErrorBody(data: ByteArray): Triple<VicuTradingErrorReason, String?, Map<String, String>>? {
        val envelope = parseConnectErrorEnvelope(data) ?: return null
        val info = envelope.errorInfo ?: return null
        val reason = info.tradingReason ?: return null
        return Triple(reason, envelope.message, info.metadata)
    }

    fun decodeProtobufErrorInfo(data: ByteArray): VicuAuthErrorInfo? {
        val info = decodeRawProtobufErrorInfo(data) ?: return null
        val reason = info.authReason ?: return null
        return VicuAuthErrorInfo(reason = reason, metadata = info.metadata)
    }

    fun decodeRawProtobufErrorInfo(data: ByteArray): VicuErrorInfo? {
        val reader = ProtobufWireReader(data)
        var rawReason = ""
        var domain = ""
        val metadata = linkedMapOf<String, String>()

        while (!reader.isAtEnd) {
            val (fieldNumber, wireType) = reader.readTag() ?: return null
            when (fieldNumber to wireType) {
                1L to 2L -> rawReason = reader.readString() ?: return null
                2L to 2L -> domain = reader.readString() ?: return null
                3L to 2L -> {
                    val entryBytes = reader.readBytes() ?: return null
                    val entryReader = ProtobufWireReader(entryBytes)
                    var key = ""
                    var value = ""
                    while (!entryReader.isAtEnd) {
                        val (entryField, entryWire) = entryReader.readTag() ?: return null
                        when (entryField to entryWire) {
                            1L to 2L -> key = entryReader.readString() ?: return null
                            2L to 2L -> value = entryReader.readString() ?: return null
                            else -> if (!entryReader.skip(entryWire)) return null
                        }
                    }
                    metadata[key] = value
                }
                else -> if (!reader.skip(wireType)) return null
            }
        }

        if (rawReason.isEmpty() || domain.isEmpty()) return null
        return VicuErrorInfo(reason = rawReason, domain = domain, metadata = metadata)
    }

    private fun decodeBase64Flexible(encoded: String): ByteArray? {
        runCatching { return Base64.getDecoder().decode(encoded) }
        var padded = encoded.replace('-', '+').replace('_', '/')
        when (padded.length % 4) {
            2 -> padded += "=="
            3 -> padded += "="
            1 -> return null
        }
        return runCatching { Base64.getDecoder().decode(padded) }.getOrNull()
    }
}

private class ProtobufWireReader(private val bytes: ByteArray) {
    private var offset = 0

    val isAtEnd: Boolean
        get() = offset >= bytes.size

    fun readTag(): Pair<Long, Long>? {
        val tag = readVarint() ?: return null
        val wireType = tag and 0x07L
        val fieldNumber = tag ushr 3
        if (fieldNumber <= 0L) return null
        return fieldNumber to wireType
    }

    fun readVarint(): Long? {
        var result = 0L
        var shift = 0
        while (offset < bytes.size && shift < 64) {
            val byteVal = bytes[offset++].toInt() and 0xFF
            result = result or ((byteVal and 0x7F).toLong() shl shift)
            if ((byteVal and 0x80) == 0) return result
            shift += 7
        }
        return null
    }

    fun readBytes(): ByteArray? {
        val lengthLong = readVarint() ?: return null
        if (lengthLong < 0L || lengthLong > Int.MAX_VALUE) return null
        val length = lengthLong.toInt()
        if (offset + length > bytes.size) return null
        val slice = bytes.copyOfRange(offset, offset + length)
        offset += length
        return slice
    }

    fun readString(): String? {
        val data = readBytes() ?: return null
        return String(data, Charsets.UTF_8)
    }

    fun skip(wireType: Long): Boolean = when (wireType) {
        0L -> readVarint() != null
        1L -> {
            if (offset + 8 > bytes.size) false else { offset += 8; true }
        }
        2L -> readBytes() != null
        5L -> {
            if (offset + 4 > bytes.size) false else { offset += 4; true }
        }
        else -> false
    }
}
