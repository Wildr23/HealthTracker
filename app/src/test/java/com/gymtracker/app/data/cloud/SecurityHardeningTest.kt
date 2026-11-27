package com.gymtracker.app.data.cloud

import com.gymtracker.app.data.prefs.SecureTokenCipher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SecurityHardeningTest {

    @Test
    fun `supabase client rejects blank and insecure http urls`() = runBlocking {
        val client = SupabaseHttpClient()

        val httpFailed = runCatching {
            client.signIn("http://example.supabase.co", "pk", "u@test.com", "pw")
        }.exceptionOrNull()
        assertTrue(httpFailed is IOException)
        assertTrue(httpFailed!!.message!!.contains("HTTPS", ignoreCase = true))

        val blankFailed = runCatching {
            client.signIn("   ", "pk", "u@test.com", "pw")
        }.exceptionOrNull()
        assertTrue(blankFailed is IOException)
    }

    @Test
    fun `secure token cipher handles blank, legacy plaintext, and corrupt encrypted payloads safely`() {
        assertNull(SecureTokenCipher.decrypt(null))
        assertNull(SecureTokenCipher.decrypt("   "))
        assertEquals("", SecureTokenCipher.encrypt(""))
        // Legacy plaintext token passes through so existing sessions are not logged out
        assertEquals("legacy.jwt.token", SecureTokenCipher.decrypt("legacy.jwt.token"))
        // Malformed encrypted payload never crashes and returns null
        assertNull(SecureTokenCipher.decrypt("enc:v1:not-valid-base64!!!"))
    }
}
