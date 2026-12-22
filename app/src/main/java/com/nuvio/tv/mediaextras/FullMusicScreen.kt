/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/homelessbrian/NuvioPlusIPTV
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.mediaextras

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.music.InAppMusic
import android.util.Log
import android.widget.Toast
import com.nuvio.tv.music.MusicViewModel
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import kotlinx.coroutines.*

/** Navigation owns the UI. The enabled profile owns music playback and downloads. */
@Composable
internal fun FullMusicScreen(session: MusicSession) {
    val app = LocalContext.current.applicationContext
    var personal by remember(session) { mutableStateOf(false) }
    var failed by remember(session) { mutableStateOf(false) }
    var ready by remember(session) { mutableStateOf(false) }
    LaunchedEffect(session) {
        try {
            InAppMusic.open(app, session.profile)
            ready = true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            Log.w("Music", "could not open", e)
            failed = true
            Toast.makeText(app, R.string.media_music_open_failed, Toast.LENGTH_LONG).show()
        }
    }
    val owner = remember(session) {
        object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    if (personal || failed) {
        if (!failed) BackHandler { session.pause(); personal = false }
        MusicScreen(session)
        return
    }
    if (!ready) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.media_music_loading))
        }
        return
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        val vm = viewModel<MusicViewModel> { MusicViewModel(app) }
        val account = viewModel<YouTubeAccountViewModel> { YouTubeAccountViewModel(app) }
        com.nuvio.tv.music.MusicScreen(vm, account) {
            session.pause()
            personal = true
        }
    }
}
