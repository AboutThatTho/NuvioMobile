package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.AmbientModeSettings
import com.nuvio.tv.domain.model.AmbientArtworkSources
import com.nuvio.tv.domain.model.AmbientTrendingPeriod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class AmbientModeDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        const val FEATURE = "ambient_mode_settings"
        private const val USE_PHOTOS = "ambient_use_photos"
        private const val PHOTO_ALBUM = "ambient_photo_album"

        /** Never synced: the pictures are on one device, so another must not be switched to them. */
        val LOCAL_ONLY_KEYS = setOf(USE_PHOTOS, PHOTO_ALBUM)
    }

    private fun store() = factory.get(profileManager.activeProfileId.value, FEATURE)

    private val enabledKey = booleanPreferencesKey("ambient_enabled")
    private val timeoutMinutesKey = intPreferencesKey("ambient_timeout_minutes")
    private val catalogKeysKey = stringPreferencesKey("ambient_catalog_keys")
    private val showDuringMusicKey = booleanPreferencesKey("ambient_show_during_music")
    private val usePhotosKey = booleanPreferencesKey(USE_PHOTOS)
    private val photoAlbumKey = stringPreferencesKey(PHOTO_ALBUM)

    private val includeCatalogsKey = booleanPreferencesKey("ambient_include_catalogs")
    private val continueWatchingCountKey = intPreferencesKey("ambient_continue_watching_count")
    private val watchlistCountKey = intPreferencesKey("ambient_watchlist_count")
    private val trendingMovieCountKey = intPreferencesKey("ambient_trending_movie_count")
    private val trendingTvCountKey = intPreferencesKey("ambient_trending_tv_count")
    private val trendingPeriodKey = stringPreferencesKey("ambient_trending_period")
    private val slideHoldSecondsKey = intPreferencesKey("ambient_slide_hold_seconds")
    private val allowTvSleepKey = booleanPreferencesKey("ambient_allow_tv_sleep")

    // Keep the profile attached to its settings so a slideshow cannot reuse another profile's cache.
    val profileSettings: Flow<Pair<Int, AmbientModeSettings>> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            pid to AmbientModeSettings(
                enabled = prefs[enabledKey] ?: true,
                timeoutMinutes = prefs[timeoutMinutesKey] ?: AmbientModeSettings.DEFAULT_TIMEOUT_MINUTES,
                catalogKeys = decodeKeys(prefs[catalogKeysKey]),
                showDuringMusic = prefs[showDuringMusicKey] ?: false,
                artwork = AmbientArtworkSources(
                    includeCatalogs = prefs[includeCatalogsKey] ?: true,
                    continueWatchingCount = AmbientArtworkSources.validCount(prefs[continueWatchingCountKey]),
                    watchlistCount = AmbientArtworkSources.validCount(prefs[watchlistCountKey]),
                    trendingMovieCount = AmbientArtworkSources.validCount(prefs[trendingMovieCountKey]),
                    trendingTvCount = AmbientArtworkSources.validCount(prefs[trendingTvCountKey]),
                    trendingPeriod = AmbientTrendingPeriod.fromApi(prefs[trendingPeriodKey])
                ),
                slideHoldSeconds = prefs[slideHoldSecondsKey]
                    ?.takeIf { it in AmbientModeSettings.SLIDE_HOLD_OPTIONS_SECONDS }
                    ?: AmbientModeSettings.DEFAULT_SLIDE_HOLD_SECONDS,
                allowTvSleep = prefs[allowTvSleepKey] ?: false,
                usePhotos = prefs[usePhotosKey] ?: false,
                photoAlbumId = prefs[photoAlbumKey]
            )
        }
    }.distinctUntilChanged()

    val settings: Flow<AmbientModeSettings> = profileSettings.map { it.second }.distinctUntilChanged()

    suspend fun setIncludeCatalogs(enabled: Boolean) {
        store().edit { it[includeCatalogsKey] = enabled }
    }

    suspend fun setContinueWatchingCount(count: Int) {
        store().edit { it[continueWatchingCountKey] = AmbientArtworkSources.validCount(count) }
    }

    suspend fun setWatchlistCount(count: Int) {
        store().edit { it[watchlistCountKey] = AmbientArtworkSources.validCount(count) }
    }

    suspend fun setTrendingMovieCount(count: Int) {
        store().edit { it[trendingMovieCountKey] = AmbientArtworkSources.validCount(count) }
    }

    suspend fun setTrendingTvCount(count: Int) {
        store().edit { it[trendingTvCountKey] = AmbientArtworkSources.validCount(count) }
    }

    suspend fun setTrendingPeriod(period: AmbientTrendingPeriod) {
        store().edit { it[trendingPeriodKey] = period.apiValue }
    }

    suspend fun setSlideHoldSeconds(seconds: Int) {
        if (seconds in AmbientModeSettings.SLIDE_HOLD_OPTIONS_SECONDS) {
            store().edit { it[slideHoldSecondsKey] = seconds }
        }
    }

    suspend fun setAllowTvSleep(allow: Boolean) {
        store().edit { it[allowTvSleepKey] = allow }
    }

    suspend fun setEnabled(enabled: Boolean) {
        store().edit { it[enabledKey] = enabled }
    }

    suspend fun setTimeoutMinutes(minutes: Int) {
        store().edit { it[timeoutMinutesKey] = minutes }
    }

    suspend fun setShowDuringMusic(enabled: Boolean) {
        store().edit { it[showDuringMusicKey] = enabled }
    }

    suspend fun setUsePhotos(enabled: Boolean) {
        store().edit { it[usePhotosKey] = enabled }
    }

    suspend fun setPhotoAlbum(albumId: String?) {
        store().edit { if (albumId == null) it.remove(photoAlbumKey) else it[photoAlbumKey] = albumId }
    }

    suspend fun setCatalogKeys(keys: List<String>) {
        val limited = keys.distinct().take(AmbientModeSettings.MAX_CATALOGS)
        store().edit { it[catalogKeysKey] = JSONArray(limited).toString() }
    }

    private fun decodeKeys(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index -> array.getString(index) }
        }.getOrDefault(emptyList())
    }
}
