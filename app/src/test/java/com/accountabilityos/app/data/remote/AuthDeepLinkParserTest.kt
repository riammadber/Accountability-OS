package com.accountabilityos.app.data.remote

import org.junit.Assert.*
import org.junit.Test

class AuthDeepLinkParserTest {

    @Test
    fun `parses otp_expired error from Supabase fragment deep link`() {
        val uri = "accountabilityos://auth-callback#error=access_denied&error_code=otp_expired&error_description=Email+link+is+invalid+or+has+expired"
        val err = AuthDeepLinkParser.parseError(uri)
        assertNotNull(err)
        assertEquals("otp_expired", err!!.errorCode)
        assertTrue(err.isExpiredOrInvalid)
        assertFalse(err.isRecovery)
        assertTrue(err.description.contains("invalid or has expired"))
    }

    @Test
    fun `parses recovery expired error from query and fragment combined`() {
        val uri = "accountabilityos://auth-callback?flow=recovery#error=access_denied&error_code=otp_expired&error_description=Link+expired"
        val err = AuthDeepLinkParser.parseError(uri)
        assertNotNull(err)
        assertTrue(err!!.isRecovery)
        assertTrue(err.isExpiredOrInvalid)

        val bnMsg = AuthDeepLinkParser.formatUserNotice(err, isBangla = true)
        assertTrue(bnMsg.contains("পাসওয়ার্ড রিসেট"))
    }

    @Test
    fun `returns null for valid auth callback with access token`() {
        val uri = "accountabilityos://auth-callback#access_token=abc&refresh_token=def&type=signup"
        assertNull(AuthDeepLinkParser.parseError(uri))
    }

    @Test
    fun `formats helpful signup expired notice mentioning login check and resend`() {
        val err = AuthDeepLinkError(
            errorCode = "otp_expired",
            description = "Email link is invalid or has expired",
            isExpiredOrInvalid = true,
            isRecovery = false
        )
        val bn = AuthDeepLinkParser.formatUserNotice(err, isBangla = true)
        val en = AuthDeepLinkParser.formatUserNotice(err, isBangla = false)
        assertTrue(bn.contains("লগইন") && bn.contains("নতুন"))
        assertTrue(en.contains("Log In") && en.contains("Resend"))
    }
}
