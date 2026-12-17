package com.nuvio.app.features.thor.redesign

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nuvio.app.features.player.dualscreen.DualScreenAppBridge
import com.nuvio.app.features.thor.ThorSections
import com.nuvio.app.features.watchprogress.toContinueWatchingItem

/**
 * The sections built for Nuvio TV Thor, on the Thor's main screen with the same look: Your Daily Dose and Anime.
 * Titles open their Nuvio pages; an anime episode in progress resumes where you left off.
 */
object ThorRedesign {
    fun install(context: Context) {
        val app = context.applicationContext
        DoseData.init(app)
        AnimeData.init(app)
        ThorSections.dose = { modifier -> Section(modifier) { DoseScreen(onOpen = ::openDetails) } }
        ThorSections.anime = { modifier ->
            Section(modifier) {
                AnimeScreen(
                    onOpen = ::openDetails,
                    onResume = { p ->
                        val entry = p.entry
                        if (entry != null) DualScreenAppBridge.navigator?.resume(entry.toContinueWatchingItem())
                        else openDetails("series", p.contentId, p.name)
                    },
                )
            }
        }
    }

    private fun openDetails(type: String, id: String, title: String) {
        DualScreenAppBridge.navigator?.openDetails(if (type == "tv") "series" else type, id, title)
    }

    @Composable
    private fun Section(modifier: Modifier, content: @Composable () -> Unit) = Box(modifier) { content() }
}
