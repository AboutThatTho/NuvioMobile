package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/**
 * The one title each profile keeps first in Continue Watching, by its content id (a whole show, not an episode).
 * Kept with the layout settings, so it syncs and is backed up as they are.
 */
@Singleton
class ContinueWatchingPinStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    private fun store(profileId: Int) = factory.get(profileId, "layout_settings")

    @OptIn(ExperimentalCoroutinesApi::class)
    val pinned: Flow<String?> = profileManager.activeProfileId
        .flatMapLatest { profileId -> store(profileId).data.map { it[CONTENT_ID] } }
        .distinctUntilChanged()

    /** Pins [contentId] in place of whatever was pinned; null unpins. */
    suspend fun pin(contentId: String?) {
        store(profileManager.activeProfileId.value).edit { prefs ->
            if (contentId.isNullOrBlank()) prefs.remove(CONTENT_ID) else prefs[CONTENT_ID] = contentId
        }
    }

    /** Unpins when one of [contentIds] is what is pinned. */
    suspend fun unpin(contentIds: Collection<String>) {
        store(profileManager.activeProfileId.value).edit { prefs ->
            if (prefs[CONTENT_ID] in contentIds) prefs.remove(CONTENT_ID)
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Access {
        fun continueWatchingPin(): ContinueWatchingPinStore
    }

    companion object {
        private val CONTENT_ID = stringPreferencesKey("continue_watching_pinned")

        fun get(context: Context): ContinueWatchingPinStore =
            EntryPointAccessors.fromApplication(context.applicationContext, Access::class.java).continueWatchingPin()
    }
}
