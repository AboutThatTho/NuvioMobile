package com.nuvio.tv.livetv.sync

import android.content.Context
import com.nuvio.tv.alerts.AlertKind
import com.nuvio.tv.alerts.AlertSettings
import com.nuvio.tv.alerts.AlertStore
import com.nuvio.tv.launcher.LauncherMenuNames
import com.nuvio.tv.ui.screens.home.HomeQuickTile
import com.nuvio.tv.ui.screens.home.HomeQuickTiles
import com.nuvio.tv.youtube.NuTubeSponsorChoices
import com.nuvio.tv.youtube.NuTubeStillWatching
import com.nuvio.tv.youtube.YouTubeNotInterested
import io.mockk.mockk
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LauncherSettingsSyncTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Before fun emptyDevice() {
        LauncherSettingsSync.storeNames.forEach { prefs(it).edit().clear().commit() }
        HomeQuickTiles.reload(context); LauncherMenuNames.reload(context); YouTubeNotInterested.reload()
    }

    private fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private fun copy() = JSONObject().also { LauncherSettingsSync.exportInto(context, it) }
    private fun merge(base: JSONObject?, local: JSONObject, remote: JSONObject) =
        LiveTvDriveSync(context, mockk(), mockk()).merge(base, local, remote, localWinsWithoutBase = false, removedHere = emptySet())

    private fun restore(data: JSONObject) {
        LauncherSettingsSync.validate(data)
        LauncherSettingsSync.restoreFrom(context, data)
    }

    @Test fun `hidden quick settings and nuTube's choices reach another device`() {
        HomeQuickTiles.setHidden(context, HomeQuickTile.BLUETOOTH, true)
        NuTubeSponsorChoices.setOfferHighlight(context, false)
        NuTubeStillWatching.setHours(context, 4)
        YouTubeNotInterested.add(context, "video1")
        val saved = copy()

        emptyDevice()
        assertTrue(HomeQuickTiles.get(context).hidden.isEmpty())
        YouTubeNotInterested.add(context, "video2")
        restore(merge(null, copy(), saved))
        assertEquals(setOf(HomeQuickTile.BLUETOOTH), HomeQuickTiles.get(context).hidden)
        assertFalse(NuTubeSponsorChoices.offerHighlight(context))
        assertEquals(4, prefs("nutube_still_watching").getInt("ask_after_hours", 0))
        assertTrue(YouTubeNotInterested.contains(context, "video1") && YouTubeNotInterested.contains(context, "video2"))
    }

    @Test fun `what to be notified about reaches another phone, but not whether it notifies`() {
        AlertStore.update(context) { it.copy(on = true, since = 5, kinds = it.kinds + AlertKind.SCORES - AlertKind.VIDEOS, quiet = true, quietFrom = 23, channels = mapOf("UC1" to "One")) }
        val saved = copy()

        emptyDevice()
        prefs("phone_alerts").edit().clear().commit()
        AlertStore.reload(context)
        assertEquals(AlertSettings(), AlertStore.now(context))
        AlertStore.update(context) { it.copy(quietTo = 6) }
        restore(merge(null, copy(), saved))
        assertEquals(
            AlertSettings(
                kinds = AlertSettings().kinds + AlertKind.SCORES - AlertKind.VIDEOS, quiet = true, quietFrom = 23, quietTo = 6, channels = mapOf("UC1" to "One")
            ),
            AlertStore.now(context)
        )
    }

    @Test fun `a name taken off in the side menu stays off`() {
        LauncherMenuNames.set(context, "app", "Short")
        val before = copy()
        LauncherMenuNames.set(context, "app", null)
        restore(merge(before, copy(), before))
        assertEquals(emptyMap<String, String>(), LauncherMenuNames.names(context).value)
    }

    @Test fun `a profile's first change is noticed`() {
        var changes = 0
        LauncherSettingsSync.observeChanges(context) { changes++ }.use {
            prefs("launcher_apps_p2").edit().putString("order", "a").commit()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        assertEquals(1, changes)
    }

    @Test fun `the launcher part switched off by an old update is on again`() {
        val store = prefs("parts_test")
        store.edit().putBoolean("sync_part_LAUNCHER", false).putBoolean("sync_part_behavior_seen", true).commit()
        assertTrue(SyncParts(store).isOn(SyncPart.LAUNCHER))
    }

    /** A new settings file has to be put in one of the two: carried by Setup Sync, or listed in [staysHere] with its kind. */
    @Test fun `every settings file is either synced or known to stay on the device`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "music-tv/kotlin").isDirectory }
        val constant = Regex("""val \w*(?:PREF|FILE)\w*\s*=\s*"([a-z][a-z0-9_]+)"""")
        val literal = Regex("""(?:getSharedPreferences|MusicProfilePrefs|ActiveProfile\.prefs\w*)\((?:context, )?"([a-z0-9_]+)"""")
        val found = listOf("app/src/main/java/com/nuvio", "music-tv/kotlin").flatMap { File(root, it).walk().filter { f -> f.extension == "kt" } }
            .map { it.readText() }.filter { "getSharedPreferences(" in it || "MusicProfilePrefs(" in it || "ActiveProfile.prefs" in it }
            .flatMap { text -> (constant.findAll(text) + literal.findAll(text)).map { it.groupValues[1] } }.toSet()
        assertTrue("The search finds the files", found.size > 60 && "launcher_clock" in found)
        assertEquals(emptySet<String>(), found - LauncherSettingsSync.storeNames - syncedElsewhere - staysHere)
    }

    /** Carried by TvSharedSettingsSync, PlaybackSettingsBackup or UsenetBackup. */
    private val syncedElsewhere = setOf("watch_party_messages", 
        "app_locale", "livetv_app_icon", "livetv_dns", "multiview", "seek_thumbnails", "usenet_performance", "usenet_sources",
        "nuvio_tv_autosync", "nuvio_audio_sync_settings"
    )

    private val staysHere = setOf(
        // This device's own hardware, screen or behaviour
        "image_performance", "info_bar_carry_over", "launch_animation", "launcher_app_backgrounds", "launcher_capabilities",
        "launcher_idle_compile", "launcher_key_filter", "launcher_navigation_sounds", "launcher_safe_mode", "launcher_setup", "standby_restart",
        "launcher_sleep_timer", "launcher_volume_keys", "livetv_audio_sync", "livetv_start_guard", "livetv_start_page",
        "nutube_quality", "nuvio_audio_sync", "nuvio_seven_band_equalizer", "performance_mode", "phone_alerts", "phone_own_menu", "phone_tv_link",
        "server_configuration", "settings_sharing", "startup_splash", "tv_setup", "wake_home_recovery", "watch_queue",
        // Logins and keys kept out of every copy, and sync's own state
        "launcher_cameras", "local_playback_webhook", "nuvio_simkl_auth", "seekr", "simkl_auth_v2", "youtube_account_scopes_v3",
        "livetv_cloud_sync", "livetv_drive_folders", "livetv_drive_sync", "profile_keys", "setup_sync_vault",
        // Files on this device, history, and what is only remembered to save time
        "addon_manifest_cache", "bad_stream_links", "calendar_home", "cloud_library_playback_progress",
        "cloud_library_playback_sessions", "discover_ai_spend", "discover_rating_limit", "dismissed_signatures",
        "external_playback_pending", "launcher_recent_apps", "live_mpeg2_report", "live_tv_launcher_rows", "livetv_catchup_links", "livetv_crash_catcher",
        "livetv_network_folder_info", "livetv_once", "livetv_recording_about", "livetv_recording_art",
        "livetv_recording_episode_names", "livetv_recording_resume", "member_catalogs", "music_lyrics_choices", "mui_live_tv", "mui_on_demand",
        "nutube_bell", "nutube_channel_ids", "nutube_channel_pictures", "nutube_downloads", "nutube_last_account", "nuvio_dismissed_notifications", "nuvio_music_artist_pictures",
        "nuvio_music_first_run", "nuvio_music_listening", "nuvio_music_mood_covers", "nuvio_music_sync", "nuvio_radio_glow_colours",
        "nuvio_radio_logos", "nuvio_radio_logos_2", "onetube_not_interested", "sports_game_history", "stream_throughput",
        "usenet_indexer_state", "usenet_source_stats", "usenet_startup_diagnostics", "usenet_unplayable_releases", "usual_credits",
        "vod_adult_marks", "xtream_preferred_hosts", "youtube_progress", "youtube_progress_hidden",
        // Keys and beginnings of keys, not files
        "audio_preference", "day_", "device_", "file", "file_id", "seek_thumbs_", "subtitle_sync_", "token_", "tv_setting_v1_"
    )
}
