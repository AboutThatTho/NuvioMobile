package com.nuvio.tv.livetv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel

/**
 * Fix match for a guide listing: pick the right show or movie when the poster (or what Find &
 * stream opens) is a different title with the same name. The pick is kept per name, so every
 * airing of it on any channel, and its recordings, use it.
 */
@Composable
internal fun GuideFixMatch(viewModel: LiveTvViewModel, program: EpgProgram, channel: LiveChannel, onDone: () -> Unit) {
    val fix = viewModel.fixFor(program.title)
    val hint = com.nuvio.tv.livetv.data.LiveTvPosterResolver.typeHint(program, channel)
    val series = hint?.takeIf { it.strong }?.let { it.kind == com.nuvio.tv.livetv.data.LiveTvPosterResolver.Kind.SERIES }
    val query = if (series == true) com.nuvio.tv.livetv.data.LiveTvPosterResolver.searchTitleFor(program, channel) else program.title
    FixMatchDialog(
        title = program.title,
        initialQuery = fix?.meta?.name ?: LiveTvSearchBridge.cleanTitle(query).ifBlank { query },
        initialSeries = series,
        initialYear = if (series == true) null else program.year,
        scopeNote = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.iptv_guide_fix_match_scope),
        hasFix = fix != null,
        current = com.nuvio.tv.livetv.data.TitleMatchFixes.currentOf(fix),
        search = { q, kind, year -> viewModel.searchMatches(q, kind, year) },
        onPick = { c -> viewModel.setMatch(program.title, c); onDone() },
        onReset = { viewModel.setMatch(program.title, null); onDone() },
        onDismiss = onDone
    )
}
