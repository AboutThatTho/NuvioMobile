package com.liskovsoft.youtubeapi.service.internal

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.sharedutils.helpers.Helpers
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.app.AppService
import com.liskovsoft.youtubeapi.app.PoTokenGate
import com.liskovsoft.youtubeapi.app.ReloadPlaybackGate
import com.liskovsoft.youtubeapi.common.helpers.AppClient
import com.liskovsoft.youtubeapi.innertube.InnertubeService
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItemFormatInfo
import com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService
import java.util.concurrent.CopyOnWriteArrayList

internal object FormatInfoWrapper {
    private enum class ProviderType { INNERTUBE, LEGACY }
    private var mCachedFormatInfo: MediaItemFormatInfo? = null
    private val mInnertubeProvider: (AppClient, String, String?) -> MediaItemFormatInfo? =
        { client, videoId, clickTrackingParams -> getFormatInfoInnertube(client, videoId, clickTrackingParams) }
    private val mLegacyProvider: (AppClient, String, String?) -> MediaItemFormatInfo? =
        { client, videoId, clickTrackingParams -> getFormatInfoLegacy(client, videoId, clickTrackingParams) }
    private val lock = Any()
    // SmartTube's order: the TV clients first. TV answers with SABR streams, which play through sabr-source.
    private val CLIENT_LIST = arrayOf(
        Pair(AppClient.TV, ProviderType.LEGACY), // Supports auth. Fixes "please sign in" bug! (the best for Premium users)
        Pair(AppClient.TV_DOWNGRADED, ProviderType.LEGACY), // works with old UAs like old Cobalt and old Xbox (non-tcl players)
        Pair(AppClient.TV_SAMSUNG, ProviderType.LEGACY), // Supports auth. Still contains DASH formats
        Pair(AppClient.VISIONOS, ProviderType.LEGACY), // no url formats
        Pair(AppClient.WEB, ProviderType.INNERTUBE), // Fix video clip blocked in current location
        Pair(AppClient.WEB_EMBED, ProviderType.LEGACY), // Restricted (18+) videos (not working)
    )
    // Nuvio fork: for what can't play SABR (Shorts, previews, downloads, Music), and for a video whose SABR stream failed.
    private val PLAIN_CLIENT_LIST = arrayOf(
        // First, because it returns plain DASH streams without a proof-of-origin token.
        // The TV client below is SABR-only and spends seconds on that token before giving up.
        Pair(AppClient.VISIONOS, ProviderType.LEGACY), // no url formats
        // Second, for connections where YouTube turns VISIONOS away as a bot. Plain DASH streams without a token too.
        Pair(AppClient.TV_DOWNGRADED, ProviderType.LEGACY), // works with old UAs like old Cobalt and old Xbox (non-tcl players)
        Pair(AppClient.TV, ProviderType.LEGACY), // Supports auth. Fixes "please sign in" bug! (the best for Premium users)
        Pair(AppClient.TV_SAMSUNG, ProviderType.LEGACY), // Supports auth. Still contains DASH formats
        Pair(AppClient.WEB, ProviderType.INNERTUBE), // Fix video clip blocked in current location
        Pair(AppClient.WEB_EMBED, ProviderType.LEGACY), // Restricted (18+) videos (not working)
        //AppClient.ANDROID_REEL, // doesn't require pot and cipher (hangs on all engines)
        Pair(AppClient.WEB_SAFARI, ProviderType.LEGACY),
        Pair(AppClient.IOS, ProviderType.LEGACY),
        Pair(AppClient.GEO, ProviderType.LEGACY), // Fix video clip blocked in current location
        Pair(AppClient.MWEB, ProviderType.LEGACY), // single audio language
        //AppClient.TV_LEGACY,
        //AppClient.TV_EMBED, // single audio language
        Pair(AppClient.ANDROID_VR, ProviderType.LEGACY), // doesn't require pot and cipher (often hangs?)
        //AppClient.TV_SIMPLY, // hangs?
        //AppClient.ANDROID_SDK_LESS, // doesn't require pot (hangs on Cronet!)
    )
    private var mRecentClient: Pair<AppClient, ProviderType>? = null
    private var mNextClient: Pair<AppClient, ProviderType>? = null
    private var mIsUnplayable: Boolean = false
    private var mIsPlainStreams: Boolean = false

    // Nuvio fork: the lookups being made or waiting for the lock, and the one that has it (see stopLookup)
    private class Lookup(val videoId: String) {
        @Volatile var isStopped = false
    }
    private val mLookups = CopyOnWriteArrayList<Lookup>()
    @Volatile private var mCurrentLookup: Lookup? = null

    @JvmStatic
    fun getFormatInfo(videoId: String?, clickTrackingParams: String?): MediaItemFormatInfo? {
        if (videoId == null)
            return null

        val lookup = Lookup(videoId)
        mLookups.add(lookup)

        try {
            synchronized(lock) {
                //videoId = "K04WmBtVsOs"; // the testing video: Memories of Memories

                val cachedFormatInfo = getCachedFormatInfo(videoId)

                if (cachedFormatInfo != null) {
                    return cachedFormatInfo
                }

                mCurrentLookup = lookup

                try {
                    checkSigned()

                    val formatInfo = firstPlayable(videoId, clickTrackingParams)

                    mIsUnplayable = formatInfo?.isUnplayable ?: true

                    setCachedFormatInfo(formatInfo, clickTrackingParams)

                    return formatInfo
                } finally {
                    mCurrentLookup = null
                }
            }
        } finally {
            mLookups.remove(lookup)
            ReloadPlaybackGate.reset(videoId)
        }
    }

    /**
     * Nuvio fork: a caller that stopped waiting for [videoId] left its lookup running, and the next one waited for the lock till it had
     * asked every client. Only its request is ended, not its thread: the token or the player scripts it may be making are kept for the
     * next one, and scripts cut off half-way would count as broken.
     */
    @JvmStatic
    fun stopLookup(videoId: String) {
        val stopped = mLookups.filter { it.videoId == videoId }
        stopped.forEach { it.isStopped = true }

        if (mCurrentLookup in stopped) {
            getVideoInfoService().cancelRequest()
        }
    }

    /**
     * Nuvio fork: before each request (see stopLookup)
     */
    @JvmStatic
    fun throwIfStopped(videoId: String?) {
        val lookup = mCurrentLookup ?: return
        check(!lookup.isStopped || lookup.videoId != videoId) { "The lookup of $videoId was stopped" }
    }

    @JvmStatic
    fun switchNextClient(force: Boolean) {
        // Try to reset pot cache for the last video
        if (!force && !mIsUnplayable && (mRecentClient?.let { PoTokenGate.resetCache(it.first) } ?: false)) {
            return
        }

        // And last, try to switch the client
        switchNextClientInt()
    }

    /**
     * Nuvio fork: a new lookup starts. For [plainStreams] the clients that answer with plain DASH are asked first, and the one that
     * works isn't remembered: the next video still starts with the client SABR played with. [tvFirst] starts with a TV client
     * whatever worked last: only they have the 5.1 sound.
     */
    @JvmStatic
    fun beginLookup(plainStreams: Boolean, tvFirst: Boolean) {
        synchronized(lock) {
            if (plainStreams || mIsPlainStreams) {
                mCachedFormatInfo = null
            }

            mIsPlainStreams = plainStreams
            mNextClient = when {
                !tvFirst -> null
                plainStreams -> PLAIN_CLIENT_LIST.first { it.first == AppClient.TV_DOWNGRADED }
                else -> CLIENT_LIST[0]
            }
        }
    }

    @JvmStatic
    fun resetClient() {
        resetClientInt()
        PoTokenGate.resetCache()
    }

    @JvmStatic
    fun invalidateCache() {
        mCachedFormatInfo = null
    }

    @JvmStatic
    fun switchNextSubtitle() {
        getVideoInfoService().switchNextSubtitle()
    }

    @JvmStatic
    fun allowRestrictedVideos(allow: Boolean) {
        getVideoInfoService().allowRestrictedVideos(allow)
    }

    @JvmStatic
    fun syncWithAuthInfoIfNeeded(formatInfo: MediaItemFormatInfo?) {
        if (formatInfo == null) {
            return
        }

        if (shouldBeSynced(formatInfo) && !formatInfo.isSynced()) {
            val videoInfo = getVideoInfoService().getAuthVideoInfo(formatInfo.getVideoId(), formatInfo.getClickTrackingParams())
            formatInfo.sync(YouTubeMediaItemFormatInfo.from(videoInfo))
        }

        if (shouldBeSynced(formatInfo)) { // still not synced
            throw IllegalStateException("Update history error: the format should be synced first")
        }
    }

    private fun shouldBeSynced(formatInfo: MediaItemFormatInfo): Boolean {
        return !formatInfo.isAuth() && !formatInfo.isUnplayable() && getSignInService().isSigned
    }

    private fun firstPlayable(videoId: String, clickTrackingParams: String?): MediaItemFormatInfo? {
        return firstInfoWith(videoId, clickTrackingParams, true) { !it.isUnplayable() }
            ?: firstInfoWith(videoId, clickTrackingParams) { true } // fallback to error result
    }

    private fun firstInfoWith(videoId: String,
                              clickTrackingParams: String?,
                              persist: Boolean = false,
                              infoTester: (MediaItemFormatInfo) -> Boolean): MediaItemFormatInfo? {
        val beginClient = mNextClient ?: getClient()
        var nextClient = beginClient

        do {
            throwIfStopped(videoId)

            // NOTE: History fix. CPN should be unique per each /player fetch
            AppService.instance().resetClientPlaybackNonce()

            val result = getProvider(nextClient)(nextClient.first, videoId, clickTrackingParams)

            if (result != null && infoTester(result)) {
                mNextClient = nextClient // the next switch goes on from it
                if (persist && !mIsPlainStreams)
                    persistRecentClient(nextClient, result)
                return result
            }

            nextClient = Helpers.getNextValue(getClientList(), nextClient)
        } while (nextClient != beginClient)

        return null
    }

    private fun getProvider(client: Pair<AppClient, ProviderType>): (AppClient, String, String?) -> MediaItemFormatInfo? {
        return if (client.second == ProviderType.INNERTUBE)
            mInnertubeProvider
        else
            mLegacyProvider
    }

    private fun getFormatInfoInnertube(client: AppClient, videoId: String, clickTrackingParams: String?): MediaItemFormatInfo? {
        return InnertubeService.createFormatInfo(client, videoId)
    }

    private fun getFormatInfoLegacy(client: AppClient, videoId: String, clickTrackingParams: String?): MediaItemFormatInfo? {
        val videoInfo = getVideoInfoService().getVideoInfo(client, videoId, clickTrackingParams)

        return YouTubeMediaItemFormatInfo.from(videoInfo)
    }

    private fun getCachedFormatInfo(videoId: String?): MediaItemFormatInfo? {
        return mCachedFormatInfo?.takeIf { videoId != null && it.getVideoId() == videoId && it.isCacheActual() }
    }

    private fun setCachedFormatInfo(formatInfo: MediaItemFormatInfo?, clickTrackingParams: String?) {
        if (formatInfo == null || formatInfo.isUnplayable()) {
            mCachedFormatInfo = null
            return
        }

        mCachedFormatInfo = formatInfo
        formatInfo.setClickTrackingParams(clickTrackingParams)
    }

    private fun checkSigned() {
        getSignInService().checkAuth()
    }

    private fun getSignInService(): YouTubeSignInService {
        return YouTubeSignInService.instance()
    }

    private fun getVideoInfoService(): VideoInfoService {
        return VideoInfoService.instance()
    }

    private fun getData(): MediaServiceData {
        return MediaServiceData.instance()
    }

    private fun getClientList() = if (mIsPlainStreams) PLAIN_CLIENT_LIST else CLIENT_LIST

    private fun getClient(): Pair<AppClient, ProviderType> {
        return mRecentClient.takeUnless { mIsPlainStreams } ?: getClientList()[0]
    }

    @JvmStatic
    fun getActualClient(): AppClient {
        return (mRecentClient ?: CLIENT_LIST[0]).first
    }

    private fun switchNextClientInt() {
        mNextClient = Helpers.getNextValue(getClientList(), mNextClient ?: getClient())
    }

    private fun resetClientInt() {
        mNextClient = null
        mRecentClient = null
        persistClient(null)
    }

    private fun persistClient(client: Pair<AppClient, ProviderType>?) {
        if (!GlobalPreferences.isInitialized()) {
            return
        }

        val appClient = client?.first

        val ordinal = appClient?.ordinal ?: -1

        if (getData().clientType != ordinal)
            getData().clientType = ordinal
    }

    private fun persistRecentClient(client: Pair<AppClient, ProviderType>, videoInfo: MediaItemFormatInfo?) {
        if (videoInfo == null || videoInfo.isUnplayable()) {
            return
        }

        // Nuvio fork: WEB_EMBED is the last resort (18+ videos, or YouTube turning every other client away for a moment). Remembered, it
        // was asked first for every video after that one.
        if (client.first == AppClient.WEB_EMBED) {
            return
        }

        // Skip live and past live because they may have a glitches
        if (!videoInfo.isLive && !videoInfo.isLiveContent)
            mRecentClient = client

        persistClient(client)
    }
}
