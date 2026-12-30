package com.nuvio.tv.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spotify's sign-in can lead to Google's page, which refuses to open inside an app: the hint shows on that page only. */
class GoogleSignInPageTest {
    @Test
    fun `only Google's own sign-in page counts`() {
        assertTrue(isGoogleSignIn("https://accounts.google.com/v3/signin/identifier?continue=x"))
        assertTrue(isGoogleSignIn("https://accounts.google.co.uk/"))
        assertFalse(isGoogleSignIn("https://accounts.spotify.com/login/google?continue=https://accounts.google.com/"))
        assertFalse(isGoogleSignIn("https://accounts.google.com.example/"))
        assertFalse(isGoogleSignIn(null))
    }
}
