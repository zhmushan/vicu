package com.zhmushan.vicu.core.storage

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64

/**
 * Strict ECDSA P-256 / X9.63 / RFC 7638 / ASN.1 DER <-> IEEE P1363 (`r || s`) utilities
 * matching `VICU-SIG-V1` section 3 and iOS `Services/Signing/DeviceKeyStore.swift`.
 */
object EcP256Codec {
    private const val CURVE_COORD_SIZE = 32
    const val X963_PUBLIC_KEY_LENGTH = 65
    const val RAW_P1363_SIGNATURE_LENGTH = 64

    private val p256Params: ECParameterSpec by lazy {
        val parameters = AlgorithmParameters.getInstance("EC")
        parameters.init(ECGenParameterSpec("secp256r1"))
        parameters.getParameterSpec(ECParameterSpec::class.java)
    }

    fun ecPublicKeyToX963(publicKey: ECPublicKey): ByteArray {
        val point = publicKey.w
        val xBytes = unsignedFixedWidth(point.affineX, CURVE_COORD_SIZE)
        val yBytes = unsignedFixedWidth(point.affineY, CURVE_COORD_SIZE)
        val out = ByteArray(X963_PUBLIC_KEY_LENGTH)
        out[0] = 0x04
        System.arraycopy(xBytes, 0, out, 1, CURVE_COORD_SIZE)
        System.arraycopy(yBytes, 0, out, 1 + CURVE_COORD_SIZE, CURVE_COORD_SIZE)
        return out
    }

    fun x963ToEcPublicKey(x963: ByteArray): ECPublicKey {
        require(x963.size == X963_PUBLIC_KEY_LENGTH && x963[0] == 0x04.toByte()) {
            "Expected 65-byte uncompressed X9.63 P-256 public key."
        }
        val x = BigInteger(1, x963.copyOfRange(1, 1 + CURVE_COORD_SIZE))
        val y = BigInteger(1, x963.copyOfRange(1 + CURVE_COORD_SIZE, X963_PUBLIC_KEY_LENGTH))
        val spec = ECPublicKeySpec(ECPoint(x, y), p256Params)
        return KeyFactory.getInstance("EC").generatePublic(spec) as ECPublicKey
    }

    /**
     * Computes RFC 7638 section 3.2 JWK thumbprint (Base64URL without padding).
     */
    fun jwkThumbprint(publicKeyX963: ByteArray): String {
        if (publicKeyX963.size != X963_PUBLIC_KEY_LENGTH || publicKeyX963[0] != 0x04.toByte()) {
            return ""
        }
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val x = encoder.encodeToString(publicKeyX963.copyOfRange(1, 33))
        val y = encoder.encodeToString(publicKeyX963.copyOfRange(33, 65))
        // Members strictly in lexicographical order without whitespace (RFC 7638 §3.2).
        val canonicalJwk = """{"crv":"P-256","kty":"EC","x":"$x","y":"$y"}"""
        val digest = MessageDigest.getInstance("SHA-256").digest(canonicalJwk.toByteArray(Charsets.UTF_8))
        return encoder.encodeToString(digest)
    }

    /**
     * Converts an ASN.1 DER encoded ECDSA signature (`SEQUENCE { INTEGER r, INTEGER s }`)
     * into fixed 64-byte IEEE P1363 raw `r || s`.
     */
    fun derToRawP1363(der: ByteArray): ByteArray {
        var offset = 0
        require(der.size >= 8 && der[offset] == 0x30.toByte()) {
            "Invalid DER ECDSA signature: expected SEQUENCE tag."
        }
        offset++

        val (seqLen, afterSeqLen) = readDerLength(der, offset)
        offset = afterSeqLen
        require(offset + seqLen == der.size) {
            "Invalid DER ECDSA signature: sequence length mismatch."
        }

        val (rBytes, afterR) = readDerPositiveInteger(der, offset)
        val (sBytes, afterS) = readDerPositiveInteger(der, afterR)
        require(afterS == der.size) {
            "Invalid DER ECDSA signature: trailing bytes."
        }

        val out = ByteArray(RAW_P1363_SIGNATURE_LENGTH)
        copyRightAligned(rBytes, out, 0, CURVE_COORD_SIZE)
        copyRightAligned(sBytes, out, CURVE_COORD_SIZE, CURVE_COORD_SIZE)
        return out
    }

    /**
     * Converts a fixed 64-byte raw `r || s` signature back into ASN.1 DER for JCA verification.
     */
    fun rawP1363ToDer(raw: ByteArray): ByteArray {
        require(raw.size == RAW_P1363_SIGNATURE_LENGTH) {
            "Expected 64-byte raw P1363 signature."
        }
        val rDer = encodeDerInteger(raw.copyOfRange(0, CURVE_COORD_SIZE))
        val sDer = encodeDerInteger(raw.copyOfRange(CURVE_COORD_SIZE, RAW_P1363_SIGNATURE_LENGTH))
        val seqContentLength = 2 + rDer.size + 2 + sDer.size
        require(seqContentLength < 0x80) { "Unexpectedly large P-256 DER sequence." }

        val out = ByteArray(2 + seqContentLength)
        var pos = 0
        out[pos++] = 0x30
        out[pos++] = seqContentLength.toByte()
        out[pos++] = 0x02
        out[pos++] = rDer.size.toByte()
        System.arraycopy(rDer, 0, out, pos, rDer.size)
        pos += rDer.size
        out[pos++] = 0x02
        out[pos++] = sDer.size.toByte()
        System.arraycopy(sDer, 0, out, pos, sDer.size)
        return out
    }

    fun verifyRawP1363Signature(
        publicKeyX963: ByteArray,
        payload: ByteArray,
        rawSignature: ByteArray,
    ): Boolean {
        if (rawSignature.size != RAW_P1363_SIGNATURE_LENGTH) return false
        return runCatching {
            val publicKey = x963ToEcPublicKey(publicKeyX963)
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(publicKey)
            verifier.update(payload)
            verifier.verify(rawP1363ToDer(rawSignature))
        }.getOrDefault(false)
    }

    private fun readDerLength(bytes: ByteArray, start: Int): Pair<Int, Int> {
        require(start < bytes.size) { "Unexpected end of DER length." }
        val first = bytes[start].toInt() and 0xFF
        if (first < 0x80) {
            return first to (start + 1)
        }
        val numOctets = first and 0x7F
        require(numOctets in 1..2 && start + 1 + numOctets <= bytes.size) {
            "Unsupported DER length encoding."
        }
        var length = 0
        for (i in 0 until numOctets) {
            length = (length shl 8) or (bytes[start + 1 + i].toInt() and 0xFF)
        }
        return length to (start + 1 + numOctets)
    }

    private fun readDerPositiveInteger(bytes: ByteArray, start: Int): Pair<ByteArray, Int> {
        require(start + 2 <= bytes.size && bytes[start] == 0x02.toByte()) {
            "Invalid DER INTEGER tag."
        }
        val (len, contentStart) = readDerLength(bytes, start + 1)
        require(len >= 1 && contentStart + len <= bytes.size) {
            "Invalid DER INTEGER length."
        }
        val raw = bytes.copyOfRange(contentStart, contentStart + len)
        // Reject negative ASN.1 integers (MSB=1 without leading 0x00 sign pad).
        require((raw[0].toInt() and 0x80) == 0) {
            "DER ECDSA integer cannot be negative."
        }
        var trimmedOffset = 0
        while (trimmedOffset < raw.size - 1 && raw[trimmedOffset] == 0.toByte()) {
            // Only a single leading 0x00 is valid when the next byte has MSB=1.
            require(trimmedOffset == 0 && (raw[1].toInt() and 0x80) != 0) {
                "Non-canonical DER INTEGER leading zero padding."
            }
            trimmedOffset++
        }
        val magnitude = raw.copyOfRange(trimmedOffset, raw.size)
        require(magnitude.size <= CURVE_COORD_SIZE) {
            "P-256 coordinate/scalar exceeds 32 bytes."
        }
        return magnitude to (contentStart + len)
    }

    private fun copyRightAligned(src: ByteArray, dst: ByteArray, dstOffset: Int, width: Int) {
        val pad = width - src.size
        require(pad >= 0)
        System.arraycopy(src, 0, dst, dstOffset + pad, src.size)
    }

    private fun encodeDerInteger(unsignedBytes: ByteArray): ByteArray {
        var start = 0
        while (start < unsignedBytes.size - 1 && unsignedBytes[start] == 0.toByte()) {
            start++
        }
        val trimmed = unsignedBytes.copyOfRange(start, unsignedBytes.size)
        return if ((trimmed[0].toInt() and 0x80) != 0) {
            byteArrayOf(0x00) + trimmed
        } else {
            trimmed
        }
    }

    private fun unsignedFixedWidth(value: BigInteger, width: Int): ByteArray {
        val raw = value.toByteArray()
        val start = if (raw.size > 1 && raw[0] == 0.toByte()) 1 else 0
        val count = raw.size - start
        require(count <= width) { "BigInteger exceeds $width bytes." }
        val out = ByteArray(width)
        System.arraycopy(raw, start, out, width - count, count)
        return out
    }
}
