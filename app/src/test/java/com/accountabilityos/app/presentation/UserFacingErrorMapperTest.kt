package com.accountabilityos.app.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserFacingErrorMapperTest {

    private val rawRestError = """
        email rate limit exceeded: over_email_send_rate_limit
        URL: https://abc.supabase.co/auth/v1/signup
        Headers: [Authorization=[Bearer sb_publishable_SECRET], apikey=[sb_publishable_SECRET]]
        Http Method: POST
    """.trimIndent()

    @Test
    fun `rate limit error never leaks url headers or key`() {
        val msg = UserFacingErrorMapper.map(IllegalStateException(rawRestError), "fallback", isBangla = true)
        assertFalse(msg.contains("sb_publishable"))
        assertFalse(msg.contains("URL", ignoreCase = true))
        assertTrue(msg.contains("কয়েক মিনিট"))
    }

    @Test
    fun `unknown technical error falls back to friendly fallback`() {
        val raw = "some_internal_code\nURL: https://x.supabase.co/rest/v1/goals\nHeaders: [apikey=[k]]"
        assertEquals("গোল সেভ হয়নি", UserFacingErrorMapper.map(RuntimeException(raw), "গোল সেভ হয়নি", true))
    }

    @Test
    fun `network errors become offline message`() {
        val msg = UserFacingErrorMapper.map(java.net.UnknownHostException("Unable to resolve host x.supabase.co"), "f", false)
        assertTrue(msg.contains("internet", ignoreCase = true))
    }

    @Test
    fun `authorization errors become permission message`() {
        val msg = UserFacingErrorMapper.map(IllegalStateException("Manager authorization required"), "f", true)
        assertTrue(msg.contains("অনুমতি"))
    }

    @Test
    fun `short friendly app messages pass through unchanged`() {
        val friendly = "আপনি এই গ্রুপের একমাত্র ম্যানেজার।"
        assertEquals(friendly, UserFacingErrorMapper.map(IllegalStateException(friendly), "f", true))
    }

    @Test
    fun `authorization header in raw error is not mistaken for permission error`() {
        val raw = "duplicate key value\nURL: https://x.supabase.co/rest/v1/goals\nHeaders: [Authorization=[Bearer k]]"
        assertEquals("fb", UserFacingErrorMapper.map(RuntimeException(raw), "fb", true))
    }

    @Test
    fun `null or blank message uses fallback`() {
        assertEquals("fb", UserFacingErrorMapper.map(RuntimeException(), "fb", true))
        assertEquals("fb", UserFacingErrorMapper.map(null, "fb", true))
    }

    @Test
    fun `stack-trace like exception text uses fallback`() {
        val raw = "io.ktor.client.plugins.HttpRequestTimeoutException: x"
        val msg = UserFacingErrorMapper.map(RuntimeException(raw), "fb", true)
        assertFalse(msg.contains("io.ktor"))
    }
}
