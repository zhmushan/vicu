package com.zhmushan.vicu.core.storage

import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuLinkedIdentity
import com.zhmushan.vicu.core.model.VicuSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedStorageTest {

    @Test
    fun `AES-GCM cipher round-trips plaintext and detects tampering`() {
        val cipher = SoftwareAesGcmCipher()
        val plaintext = """{"keyId":"PK1234","secretKey":"SK5678"}""".toByteArray()
        val ciphertext = cipher.encrypt(plaintext)
        assertEquals(String(plaintext), String(cipher.decrypt(ciphertext)))

        // Tamper last tag byte
        val tampered = ciphertext.copyOf()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0xFF).toByte()
        assertTrue(runCatching { cipher.decrypt(tampered) }.isFailure)
    }

    @Test
    fun `encrypted credential store isolates Paper and Live environments`() {
        val blob = InMemoryEncryptedBlobStorage(SoftwareAesGcmCipher())
        val store = EncryptedCredentialStore(blob)

        val paper = AlpacaCredentials("PK_PAPER_1234", "SK_PAPER_SECRET", TradeEnvironment.PAPER)
        val live = AlpacaCredentials("AK_LIVE_9999", "SK_LIVE_SECRET", TradeEnvironment.LIVE)

        store.save(paper)
        store.save(live)

        assertTrue(store.hasCredentials(TradeEnvironment.PAPER))
        assertTrue(store.hasCredentials(TradeEnvironment.LIVE))
        assertEquals(paper, store.load(TradeEnvironment.PAPER))
        assertEquals(live, store.load(TradeEnvironment.LIVE))

        store.delete(TradeEnvironment.PAPER)
        assertFalse(store.hasCredentials(TradeEnvironment.PAPER))
        assertEquals(live, store.load(TradeEnvironment.LIVE))

        store.clearAll()
        assertNull(store.load(TradeEnvironment.LIVE))
    }

    @Test
    fun `encrypted vicu session store saves, loads, and clears session`() {
        val blob = InMemoryEncryptedBlobStorage(SoftwareAesGcmCipher())
        val store = EncryptedVicuSessionStore(blob)

        assertNull(store.load())

        val session = VicuSession(
            accessToken = "at-token-123",
            accessExpiresAtEpochMs = 1_700_000_600_000L,
            refreshToken = "rt-token-456",
            refreshExpiresAtEpochMs = 1_702_000_000_000L,
            userId = "user-1",
            displayName = "Vicu Trader",
            identities = listOf(
                VicuLinkedIdentity(
                    id = "id-1",
                    provider = "alpaca",
                    subject = "acct-uuid-1",
                    env = "paper",
                    label = "Alpaca paper ••1234",
                    createdAtEpochMs = 1_700_000_000_000L,
                    lastLoginAtEpochMs = 1_700_000_000_000L,
                    oauthConnected = true,
                ),
            ),
        )

        store.save(session)
        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals(session, loaded)

        store.clear()
        assertNull(store.load())
    }
}
