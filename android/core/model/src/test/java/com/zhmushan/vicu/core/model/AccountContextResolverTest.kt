package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AccountContextResolverTest {

    @Test
    fun `resolves direct, hybrid, mismatch, pure OAuth, and expired states matching iOS`() {
        val nowMs = 1_700_000_000_000L
        val directCreds = AlpacaCredentials("PKTEST12345678", "SKTESTSECRET", TradeEnvironment.PAPER)
        val idPaperA = VicuLinkedIdentity(
            id = "id-paper-a",
            provider = "alpaca",
            subject = "alpaca-acct-uuid-111",
            env = "paper",
            label = "Alpaca paper ••1111",
            createdAtEpochMs = nowMs - 3_600_000L,
            lastLoginAtEpochMs = nowMs - 600_000L,
            oauthConnected = true,
        )
        val idPaperB = VicuLinkedIdentity(
            id = "id-paper-b",
            provider = "alpaca",
            subject = "alpaca-acct-uuid-222",
            env = "paper",
            label = "Alpaca paper ••2222",
            createdAtEpochMs = nowMs - 1_800_000L,
            lastLoginAtEpochMs = nowMs,
            oauthConnected = true,
        )
        val session = VicuSession(
            accessToken = "at-1",
            accessExpiresAtEpochMs = nowMs + 600_000L,
            refreshToken = "rt-1",
            refreshExpiresAtEpochMs = nowMs + 86_400_000L,
            userId = "user-1",
            displayName = "Trader",
            identities = listOf(idPaperA, idPaperB),
        )

        // A: Hybrid
        val hybrid = AccountContextResolver.resolve(
            environment = TradeEnvironment.PAPER,
            directCredentials = directCreds,
            localAlpacaAccountId = "ALPACA-ACCT-UUID-111",
            session = session,
            preferredIdentityId = null,
        )
        assertEquals(BrokerExecutionRoute.Direct(directCreds), hybrid.context?.route)
        assertEquals("id-paper-a", hybrid.context?.serverOAuthIdentityId)
        assertEquals(AccountConnectionModeKind.HYBRID, hybrid.context?.modeKind)
        assertNull(hybrid.mismatchedServerIdentity)

        // B: Direct with mismatched subject
        val mismatch = AccountContextResolver.resolve(
            environment = TradeEnvironment.PAPER,
            directCredentials = directCreds,
            localAlpacaAccountId = "alpaca-acct-uuid-999",
            session = session,
            preferredIdentityId = null,
        )
        assertEquals(AccountConnectionModeKind.DIRECT_ONLY, mismatch.context?.modeKind)
        assertNull(mismatch.context?.serverOAuthIdentityId)
        assertNotNull(mismatch.mismatchedServerIdentity)

        // C: Pure OAuth default (latest lastLoginAtEpochMs wins) vs preferred
        val pureDefault = AccountContextResolver.resolve(
            environment = TradeEnvironment.PAPER,
            directCredentials = null,
            localAlpacaAccountId = null,
            session = session,
            preferredIdentityId = null,
        )
        assertEquals(
            BrokerExecutionRoute.VicuManaged(BrokerProvider.ALPACA, "id-paper-b", "alpaca-acct-uuid-222"),
            pureDefault.context?.route,
        )

        val purePreferred = AccountContextResolver.resolve(
            environment = TradeEnvironment.PAPER,
            directCredentials = null,
            localAlpacaAccountId = null,
            session = session,
            preferredIdentityId = "id-paper-a",
        )
        assertEquals(
            BrokerExecutionRoute.VicuManaged(BrokerProvider.ALPACA, "id-paper-a", "alpaca-acct-uuid-111"),
            purePreferred.context?.route,
        )
        assertNotEquals(pureDefault.context?.cacheScopeId, purePreferred.context?.cacheScopeId)

        // D: Disabling implicit fallback requires preferred identity
        val locked = AccountContextResolver.resolve(
            environment = TradeEnvironment.PAPER,
            directCredentials = null,
            localAlpacaAccountId = null,
            session = session,
            preferredIdentityId = null,
            allowsImplicitIdentityFallback = false,
        )
        assertNull(locked.context)

        // E: Expired OAuth grant
        val expiredSession = session.copy(identities = listOf(idPaperA.copy(oauthConnected = false)))
        val expired = AccountContextResolver.resolve(
            environment = TradeEnvironment.PAPER,
            directCredentials = null,
            localAlpacaAccountId = null,
            session = expiredSession,
            preferredIdentityId = null,
        )
        assertNull(expired.context)
        assertEquals("id-paper-a", expired.expiredServerIdentity?.id)
    }
}
