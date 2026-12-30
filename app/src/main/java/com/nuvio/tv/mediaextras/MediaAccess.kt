/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/homelessbrian/NuvioPlusIPTV
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.mediaextras

import com.nuvio.tv.launcher.openPlayer
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.navigation.musicVideoRoute
import com.nuvio.tv.youtube.NuTubeBackground
import com.music.bitchord.data.model.Song
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal val LocalMediaAccess = compositionLocalOf<MediaAccess?> { null }

internal class MediaAccess(
    val profile: Int, val music: MusicSession, val openVideos: () -> Unit,
    /** Opens the Music page; Settings › Music uses it for Integrations, which live on the page. */
    val openMusic: () -> Unit = {},
    /** Opens a song's music video in nuTube's player (MusicVideoSession). */
    val openMusicVideo: (Song) -> Unit = {},
)

@Composable
internal fun rememberMediaAccess(profile: Int, route: String?, nav: NavHostController): MediaAccess {
    val context = LocalContext.current.applicationContext
    val music = remember(profile) { MusicSession(context, profile) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(music) {
        // Another profile's, still playing from before Nuvio was closed.
        MusicRuntime.current?.takeIf { it.profile != profile }?.close(context)
        onDispose { if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || !musicPlaysOn()) music.close() }
    }
    // Music plays on while you browse Nuvio. Leaving it for another app or standby pauses it on a TV.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (!musicPlaysOn(MobileMode.screenIsOff(context))) music.pause() }
    // A nuTube video carried on has its own rules (NuTubeBackground), but Live TV stops that too.
    LaunchedEffect(route, music) {
        val live = route == Screen.LiveTvPlayer.route || route == Screen.LiveTvMultiview.route ||
            route == Screen.SportsMultiview.route
        if (live) NuTubeBackground.stop()
        if (route != Screen.Music.route && !NuTubeBackground.isCarrying &&
            (route == Screen.Player.route || live)) music.pause()
    }
    LaunchedEffect(music) {
        context.livePlayback().state.map { it.isPlaying }.distinctUntilChanged().collect {
            if (it) {
                NuTubeBackground.stop()
                music.pause()
            }
        }
    }
    return remember(profile, music, nav) {
        MediaAccess(
            profile, music,
            openVideos = { nav.navigate(Screen.YouTube.route) { launchSingleTop = true } },
            openMusic = { nav.navigate(Screen.Music.route) { launchSingleTop = true } },
            openMusicVideo = { nav.openPlayer(musicVideoRoute(it)) },
        )
    }
}

/**
 * A phone's music goes on when Nuvio is left or closed, with its player in the notification shade. So does a nuTube
 * video's background sound, but not a video in the small window, which is left behind, unless only the screen went off
 * ([screenOff]).
 */
internal fun musicPlaysOn(screenOff: Boolean = false): Boolean = MobileMode.phoneDevice &&
    (screenOff || !(NuTubeBackground.isCarrying && NuTubeBackground.inWindow)) &&
    InAppMusic.state.value.let { it.isPlaying || it.isBuffering }

internal fun Context.livePlayback() =
    EntryPointAccessors.fromApplication(applicationContext, CalendarEntryPoint::class.java).liveTvPlayback()

/** The Music page. */
@Composable
internal fun MusicDestination() {
    val access = LocalMediaAccess.current ?: return
    // Music highlights in the Appearance accent colour, like the Modern pages.
    com.nuvio.tv.livetv.mui.MuiSyncColors()
    key(access.profile) { FullMusicScreen(access.music, access.openMusicVideo) }
}
