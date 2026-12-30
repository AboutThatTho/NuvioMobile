package com.nuvio.tv.livetv.sports

import com.nuvio.tv.core.image.RemoteScroll
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps the point spreads in [file], so a game's line from before its start is still there during it, and [ask]s for
 * the lines of games on screen without one (only wanted while Point Spread is on, see [SportsSpreads.want]).
 */
internal class SportsSpreadStore(private val scope: CoroutineScope, private val file: File, ask: suspend (SportsEvent) -> SportsSpreads.Line?) {
    private val lookup = SportsSpreadLookup(scope, still = { withContext(Dispatchers.Main) { RemoteScroll.awaitIdle() } }, ask = ask)

    @OptIn(FlowPreview::class)
    suspend fun run() {
        runCatching { if (file.exists()) SportsSpreads.load(file.readText(), System.currentTimeMillis()) }
        scope.launch { SportsSpreads.wanted.collect { lookup.want(it) } }
        SportsSpreads.lines.drop(1).debounce(SAVE_MS).collect { lines ->
            runCatching {
                file.parentFile?.mkdirs()
                file.writeText(SportsSpreads.encode(lines))
            }
        }
    }

    private companion object { const val SAVE_MS = 5_000L }
}
