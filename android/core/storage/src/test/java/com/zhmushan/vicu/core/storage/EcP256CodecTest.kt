package com.zhmushan.vicu.core.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class EcP256CodecTest {

    @Test
    fun `software P256 key exports 65-byte X963 and RFC 7638 JWK thumbprint`() {
        val key = SoftwareDeviceSigningKey()
        val x963 = key.publicKeyX963
        assertEquals(65, x963.size)
        assertEquals(0x04.toByte(), x963[0])

        val encoder = Base64.getUrlEncoder().withoutPadding()
        val x = encoder.encodeToString(x963.copyOfRange(1, 33))
        val y = encoder.encodeToString(x963.copyOfRange(33, 65))
        val expectedJwk = """{"crv":"P-256","kty":"EC","x":"$x","y":"$y"}"""
        val expectedThumbprint = encoder.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(expectedJwk.toByteArray(Charsets.UTF_8)),
        )
        assertEquals(expectedThumbprint, key.keyId)
    }

    @Test
    fun `DER to raw P1363 handles 33-byte padded integers, short integers, and round-trips verification`() {
        val key = SoftwareDeviceSigningKey()
        val payload = "vicu-sig-v1-test-payload".toByteArray()

        // Run 50 signings to exercise both 32-byte and 33-byte (0x00 sign-padded) r/s coordinates.
        repeat(50) { idx ->
            val msg = payload + idx.toByte()
            val raw = key.signRawP1363(msg)
            assertEquals(64, raw.size)
            assertTrue(EcP256Codec.verifyRawP1363Signature(key.publicKeyX963, msg, raw))
            assertFalse(EcP256Codec.verifyRawP1363Signature(key.publicKeyX963, msg + 0x01, raw))
        }

        // Hand-craft DER where r is 33 bytes (0x00 + 0x80..), s is 31 bytes (left-padded with 0x00).
        val rHighBit = ByteArray(32) { 0x11 }.also { it[0] = 0x8F.toByte() }
        val sShort = ByteArray(31) { 0x22 }
        val der = byteArrayOf(
            0x30,
            (2 + 33 + 2 + 31).toByte(),
            0x02,
            33.toByte(),
            0x00,
        ) + rHighBit + byteArrayOf(0x02, 31.toByte()) + sShort

        val normalized = EcP256Codec.derToRawP1363(der)
        assertEquals(64, normalized.size)
        assertArrayEquals(rHighBit, normalized.copyOfRange(0, 32))
        assertArrayEquals(byteArrayOf(0x00) + sShort, normalized.copyOfRange(32, 64))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `DER to raw P1363 rejects malformed negative ASN1 integer`() {
        val invalidDer = byteArrayOf(
            0x30,
            6.toByte(),
            0x02,
            1.toByte(),
            0x80.toByte(), // negative MSB without 0x00 sign byte
            0x02,
            1.toByte(),
            0x01,
        )
        EcP256Codec.derToRawP1363(invalidDer)
    }

    @Test
    fun `pending key never overwrites active key until committed`() {
        val store = InMemoryDeviceKeyStore()
        assertNull(store.loadSigningKey())

        val first = store.generatePendingKey()
        assertNull(store.loadSigningKey())

        first.commit()
        assertEquals(first.keyId, store.loadSigningKey()?.keyId)

        val second = store.generatePendingKey()
        assertNotEquals(first.keyId, second.keyId)
        assertEquals(first.keyId, store.loadSigningKey()?.keyId)

        second.commit()
        assertEquals(second.keyId, store.loadSigningKey()?.keyId)
        assertNotNull(store.loadSigningKey())

        store.clear()
        assertNull(store.loadSigningKey())
    }
}
