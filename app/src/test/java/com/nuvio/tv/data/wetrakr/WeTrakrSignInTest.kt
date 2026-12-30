package com.nuvio.tv.data.wetrakr

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeTrakrSignInTest {
    private class Memory : WeTrakrAuthPersistence {
        val saved = mutableMapOf<Int, String?>()
        override fun read(profileId: Int) = saved[profileId]
        override fun write(profileId: Int, value: String?) { saved[profileId] = value }
        override fun clear() = saved.clear()
    }

    private var now = 1_000_000L
    private val answers = ArrayDeque<Pair<Int, String>>()
    private val asked = mutableListOf<String>()
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        asked += "${request.method} ${request.url.encodedPath} ${request.header("Authorization")}"
        val (code, body) = answers.removeFirst()
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()
    private val store = WeTrakrAuthStore(Memory(), now = { now })
    private val api = WeTrakrApiClient(store, http) { now }

    @Test fun `the link carries the code and approval signs in`() = runTest {
        answers += 200 to """{"device_code":"d","user_code":"AB 12","verification_url":"https://wetrakr.com/activate","expires_in":600,"interval":5}"""
        answers += 400 to """{"error":"authorization_pending"}"""
        answers += 200 to """{"access_token":"a","refresh_token":"r","expires_in":3600}"""
        val pending = api.requestDeviceCode()
        assertEquals("https://wetrakr.com/activate/?code=AB+12", pending.verificationUrl)
        assertTrue(store.beginAuthorization(pending, store.scope()))
        assertTrue(store.state.value.awaitingApproval)
        assertEquals(WeTrakrDevicePoll.Pending, api.pollDeviceToken("d"))
        val approved = api.pollDeviceToken("d") as WeTrakrDevicePoll.Approved
        store.authorize(approved.tokens, store.scope())
        assertTrue(store.state.value.isAuthenticated)
        assertFalse(store.state.value.awaitingApproval)
    }

    @Test fun `an old sign-in is renewed before it is used`() = runTest {
        store.authorize(WeTrakrTokens("old", "r1", now + 1_000L, "me"), store.scope())
        answers += 200 to """{"access_token":"new","new_refresh_token":"r2","expires_in":9000000}"""
        answers += 200 to """{"info":{"username":"me"},"plan":"free"}"""
        api.account(store.scope())
        assertEquals(listOf("POST /oauth/token/refresh null", "GET /account/settings Bearer new"), asked)
        assertEquals("r2", store.refreshToken())
    }

    @Test fun `each profile has its own account`() {
        store.authorize(WeTrakrTokens("a", "r", null, "one"), store.scope())
        store.selectProfile(2)
        assertFalse(store.state.value.isAuthenticated)
        assertNull(store.accessToken())
        store.selectProfile(1)
        assertEquals("one", store.state.value.user?.username)
    }

    @Test fun `a half watched film resumes by its percentage`() {
        val media = WeTrakrMedia(1, "movie", "Film", ids = WeTrakrIds(imdb = "tt1"), runtimeMinutes = 100)
        val snapshot = WeTrakrSyncSnapshot(userId = 1, playback = listOf(WeTrakrPlayback("movie", media, progressPercent = 40.0, trackedAtEpochMs = 5)))
        val progress = WeTrakrProjection(snapshot).progress.single()
        assertEquals(40f, progress.progressPercent)
        assertEquals("wetrakr", progress.trackingProviderId)
        assertEquals("tt1", progress.contentId)
    }
}
