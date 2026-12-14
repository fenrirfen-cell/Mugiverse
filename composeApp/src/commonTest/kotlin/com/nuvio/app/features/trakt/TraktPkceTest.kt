package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TraktPkceTest {
    @Test
    fun pkceCodeExchangeSendsVerifierAndNoSecret() {
        val body = traktTokenBody(
            grant = "authorization_code", clientId = "id", clientSecret = "",
            redirectUri = "mugiverse://auth/trakt", code = "c", codeVerifier = "v",
        )
        assertEquals(setOf("grant_type", "client_id", "redirect_uri", "code", "code_verifier"), body.keys)
        assertFalse("client_secret" in body)
    }

    @Test
    fun secretIsStillSentWhenTheAppHasOne() {
        val body = traktTokenBody(grant = "refresh_token", clientId = "id", clientSecret = "s", redirectUri = "r", refreshToken = "t")
        assertTrue("client_secret" in body)
        assertFalse("code_verifier" in body)
    }

    @Test
    fun challengeIsRfc7636S256() {
        // RFC 7636 appendix B example
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", traktCodeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }
}
