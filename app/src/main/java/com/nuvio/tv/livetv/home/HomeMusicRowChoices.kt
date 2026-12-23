package com.nuvio.tv.livetv.home

import android.util.Log
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.radio.RadioCollections
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Which list a [MusicRowChoice] is under. */
internal enum class MusicRowSection(val title: Int) {
    OWN(R.string.music_section_playlists), ACCOUNT(R.string.music_home_from_account), RADIO(R.string.radio_collections)
}

/** A playlist or radio collection a Home row can show. */
internal data class MusicRowChoice(val source: String, val name: String, val count: Int?, val section: MusicRowSection)

/** Your playlists, the YouTube Music account's and your radio collections, read once [wanted]; null while loading. */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun rememberMusicRowChoices(wanted: Boolean): List<MusicRowChoice>? {
    val context = LocalContext.current.applicationContext
    val choices by produceState<List<MusicRowChoice>?>(null, wanted) {
        if (!wanted) return@produceState
        RadioCollections.init(context)
        val radio = RadioCollections.all.value.map {
            MusicRowChoice(MusicHomeFeed.RADIO_COLLECTION + it.id, it.name, it.stations.size, MusicRowSection.RADIO)
        }
        value = try {
            val music = InAppMusic.open(context)
            withContext(Dispatchers.IO) {
                music.musicLibrary.init(context)
                val own = music.musicLibrary.playlists.value.map {
                    MusicRowChoice(MusicHomeFeed.PLAYLIST + it.id, it.name, it.songs.size, MusicRowSection.OWN)
                }
                val account = music.musicAccountRepository
                account.init(context)
                val signedIn = if (account.isSignedIn()) account.library().getOrNull()?.playlists.orEmpty() else emptyList()
                own + signedIn.map { MusicRowChoice(MusicHomeFeed.ACCOUNT_PLAYLIST + it.id, it.title, it.count, MusicRowSection.ACCOUNT) } + radio
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            Log.w("HomeMusicRows", "couldn't list playlists", e)
            radio
        }
    }
    return choices
}

/** Add a Row's list of playlists and radio collections. */
internal fun LazyListScope.musicRowChoices(
    choices: List<MusicRowChoice>?,
    first: FocusRequester,
    onFocused: (Int, Int) -> Unit,
    onPick: (MusicRowChoice) -> Unit
) {
    if (choices.isNullOrEmpty()) {
        emptyNote { stringResource(if (choices == null) R.string.home_rows_pick_music_loading else R.string.home_rows_pick_music_none) }
        return
    }
    choices.forEachIndexed { i, choice ->
        if (i == 0 || choices[i - 1].section != choice.section) item(key = "h_${choice.section}") { Heading(stringResource(choice.section.title)) }
        item(key = choice.source) {
            // The list opens before it's filled: the first choice takes the highlight when it arrives.
            if (i == 0) LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
            Choice(
                icon = null,
                title = choice.name,
                subtitle = null,
                value = choice.count?.let {
                    pluralStringResource(if (choice.section == MusicRowSection.RADIO) R.plurals.radio_collection_station_count else R.plurals.home_rows_music_songs_count, it, it)
                },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                onFocused = { onFocused(i + 1, choices.size) },
                onClick = { onPick(choice) }
            )
        }
    }
}

/** Whether a Music row can be shuffled: rows of songs and pins; not lists of playlists or mixes, nor stations. */
private fun canShuffle(source: String): Boolean =
    !MusicHomeFeed.isRadio(source) && source != MusicHomeFeed.PLAYLISTS && source != MusicHomeFeed.DAILY_MIXES && source != MusicHomeFeed.YT_MIXES

/** A Music row's own option: a random order each time Home opens. */
internal fun LazyListScope.musicRowOptions(row: HomeLiveRow, save: (HomeLiveRow) -> Unit) {
    if (row.kind != HomeLiveRow.KIND_MUSIC || !canShuffle(row.source)) return
    val shuffled = row.sort == MusicHomeFeed.SHUFFLED
    item(key = "music_order") {
        SettingsToggleRow(
            title = stringResource(R.string.home_rows_music_shuffle),
            subtitle = stringResource(R.string.home_rows_music_shuffle_hint),
            checked = shuffled,
            onToggle = { save(row.copy(sort = if (shuffled) "yours" else MusicHomeFeed.SHUFFLED)) }
        )
    }
}
