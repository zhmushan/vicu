package com.zhmushan.vicu.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable(with = TradeEnvironmentSerializer::class)
enum class TradeEnvironment(val rawValue: String) {
    @SerialName("live")
    LIVE("live"),

    @SerialName("paper")
    PAPER("paper"),
    ;

    val alpacaTradingBaseUrl: String
        get() = when (this) {
            PAPER -> "https://paper-api.alpaca.markets"
            LIVE -> "https://api.alpaca.markets"
        }

    val alpacaHost: String
        get() = when (this) {
            PAPER -> "paper-api.alpaca.markets"
            LIVE -> "api.alpaca.markets"
        }

    val alpacaTradeStreamWsUrl: String
        get() = when (this) {
            PAPER -> "wss://paper-api.alpaca.markets/stream"
            LIVE -> "wss://api.alpaca.markets/stream"
        }

    val protoAlpacaEnv: String
        get() = when (this) {
            PAPER -> "ALPACA_ENV_PAPER"
            LIVE -> "ALPACA_ENV_LIVE"
        }

    val protoAccountEnv: String
        get() = when (this) {
            PAPER -> "ACCOUNT_ENV_PAPER"
            LIVE -> "ACCOUNT_ENV_LIVE"
        }

    companion object {
        fun fromRaw(raw: String?): TradeEnvironment? {
            val normalized = raw?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.rawValue == normalized }
        }
    }
}

object TradeEnvironmentSerializer : KSerializer<TradeEnvironment> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("TradeEnvironment", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: TradeEnvironment) {
        encoder.encodeString(value.rawValue)
    }

    override fun deserialize(decoder: Decoder): TradeEnvironment {
        val raw = decoder.decodeString()
        return TradeEnvironment.fromRaw(raw)
            ?: throw IllegalArgumentException("Unsupported TradeEnvironment: $raw")
    }
}
