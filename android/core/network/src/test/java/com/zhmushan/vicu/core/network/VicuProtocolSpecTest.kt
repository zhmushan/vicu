package com.zhmushan.vicu.core.network

import org.junit.Assert.assertEquals
import org.junit.Test

class VicuProtocolSpecTest {

    @Test
    fun `empty body sha256 base64url matches VICU-SIG-V1 golden digest`() {
        assertEquals(
            VicuSignatureSpec.EMPTY_BODY_DIGEST,
            VicuSignatureSpec.sha256Base64Url(ByteArray(0)),
        )
    }

    @Test
    fun `oauth callback scheme matches vicu deep link contract`() {
        assertEquals("vicu", VicuEndpoints.OAUTH_CALLBACK_SCHEME)
    }
}
