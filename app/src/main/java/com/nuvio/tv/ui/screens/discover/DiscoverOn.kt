package com.nuvio.tv.ui.screens.discover

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.data.local.DiscoverStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DiscoverStoreEntryPoint {
    fun discoverStore(): DiscoverStore
}

/** Null only in a test whose app has none. */
internal fun discoverStoreOrNull(context: Context): DiscoverStore? =
    runCatching { EntryPointAccessors.fromApplication(context.applicationContext, DiscoverStoreEntryPoint::class.java).discoverStore() }.getOrNull()

/** Whether Discover makes picks for this profile ([DiscoverStore.on]); off, its lines and buttons outside the page go too. */
@Composable
internal fun rememberDiscoverOn(): Boolean {
    val context = LocalContext.current
    val store = remember(context) { discoverStoreOrNull(context) }
    val on by remember(store) { store?.on ?: flowOf(true) }.collectAsStateWithLifecycle(initialValue = store?.onNow ?: true)
    return on
}

/** Which Discover this profile's page is: ours, or base Nuvio's. Only the switch counts: a remote button opens the page with Discover off the menu too. */
@Composable
internal fun rememberDiscoverPersonalized(): Boolean {
    val context = LocalContext.current
    val store = remember(context) { discoverStoreOrNull(context) }
    val personalized by remember(store) { store?.profile?.map { it.settings.personalized } ?: flowOf(true) }
        .collectAsStateWithLifecycle(initialValue = store?.personalizedNow ?: true)
    return personalized
}
