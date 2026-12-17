package com.nuvio.tv.thor.dose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.dailydose.Found
import com.nuvio.tv.thor.ui.Blurb
import com.nuvio.tv.thor.ui.HeroTitle
import com.nuvio.tv.thor.ui.Look
import com.nuvio.tv.thor.ui.MetaLine
import com.nuvio.tv.thor.ui.Pill
import com.nuvio.tv.thor.ui.PosterTile
import com.nuvio.tv.thor.ui.Showcase
import com.nuvio.tv.thor.ui.shelf
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Green = Color(0xFF3DDC84)
private val DoseTeal = Color(0xFF0FB9B1)

/** Your Daily Dose: new rows to discover every day, picked from what you watch. */
@Composable
fun DoseScreen(nav: NavHostController) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { DoseData.init(context) }
    var rows by remember { mutableStateOf<List<DoseRow>?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    var keyPanel by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf<Pair<Found, DoseRow>?>(null) }
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())) }

    LaunchedEffect(version) {
        rows = null
        focused = null
        val loaded = runCatching { DoseData.today() }.getOrDefault(emptyList())
        rows = loaded
        loaded.firstOrNull()?.let { r -> r.items.firstOrNull()?.let { focused = it to r } }
    }

    fun open(f: Found) {
        note = "Opening ${f.title}…"
        scope.launch {
            val found = DoseData.imdbFor(f)
            if (found != null) {
                note = null
                nav.navigate(Screen.Detail.createRoute(found.first, found.second))
            } else {
                note = "Couldn't find \"${f.title}\" in Nuvio's catalog. Try Search."
            }
        }
    }

    val hero = focused?.first
    val detail by produceState<DoseDetail?>(null, hero) { value = null; if (hero != null) value = runCatching { DoseData.detail(hero) }.getOrNull() }
    Box(Modifier.fillMaxSize()) {
        Showcase(
            backdrop = hero?.backdrop ?: hero?.poster,
            tint = DoseTeal,
            header = {
                Text("Your Daily Dose", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(14.dp))
                Text(
                    note ?: DoseData.aiProblem?.let { "$today · $it" } ?: "$today · new rows every midnight",
                    color = if (note != null) Look.Gold else Look.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
                Pill("Shuffle today") { DoseData.reroll(); version++ }
                Spacer(Modifier.width(10.dp))
                Pill(if (DoseData.aiKey != null) "AI rows: on" else "Add AI rows") { keyPanel = true }
            },
            hero = {
                if (hero == null) {
                    HeroTitle("Your Daily Dose")
                    Blurb(if (rows == null) "Picking today's rows…" else DoseData.problem ?: "Couldn't load today's rows. Check the connection and try Shuffle today.", lines = 5)
                } else {
                    focused?.second?.let { r -> Text(r.recipe.title.uppercase(), color = DoseTeal, fontSize = 12.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(bottom = 8.dp)) }
                    val logo = detail?.logo
                    if (logo != null) {
                        AsyncImage(logo, contentDescription = hero.title, contentScale = ContentScale.Fit, alignment = Alignment.CenterStart, modifier = Modifier.height(72.dp).width(320.dp))
                    } else {
                        HeroTitle(hero.title)
                    }
                    val pct = (hero.rating * 10).toInt()
                    MetaLine(
                        parts = listOfNotNull(
                            hero.year?.toString(),
                            detail?.genreNames?.take(2)?.joinToString(", ")?.ifBlank { null },
                            detail?.runtime?.let { m -> if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" },
                            if (hero.type == "tv") "Series" else null,
                        ),
                        lead = pct.takeIf { it > 0 }?.let { "$it% rating" },
                        leadColor = if (pct >= 70) Green else Look.Gold,
                    )
                    Blurb(hero.overview)
                    focused?.second?.recipe?.why?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = Look.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            },
        ) {
            val list = rows.orEmpty()
            for (row in list) {
                shelf("row-${row.recipe.id}", row.recipe.title) {
                    items(row.items, key = { it.type + it.tmdbId }) { f ->
                        PosterTile(
                            image = f.poster, title = f.title,
                            caption = listOfNotNull(f.year?.toString(), (f.rating * 10).toInt().takeIf { it > 0 }?.let { "$it%" }).joinToString(" · "),
                            onFocus = { focused = f to row },
                            onClick = { open(f) },
                        )
                    }
                    item(key = "feedback") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 40.dp, start = 6.dp)) {
                            Pill("More like this") {
                                DoseData.moreLikeThis(row.recipe)
                                note = "More like \"${row.recipe.title}\" from tomorrow"
                            }
                            Pill("Not for me") {
                                DoseData.notForMe(row.recipe)
                                note = "\"${row.recipe.title}\" won't come back for a month"
                                rows = rows?.filterNot { it.recipe.id == row.recipe.id }
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(visible = keyPanel, enter = fadeIn(), exit = fadeOut()) {
            KeyPanel(onClose = { keyPanel = false; version++ })
        }
    }
}

/** Optional AI rows: paste a free Gemini key on your phone. */
@Composable
private fun KeyPanel(onClose: () -> Unit) {
    val url = remember { com.nuvio.tv.thor.chat.PhoneChatServer.url()?.replace("/?k=", "/dose?k=") }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 300, 1).asImageBitmap() }.getOrNull() } }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(RoundedCornerShape(22.dp)).background(Look.Card).padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(520.dp)) {
                Text(if (DoseData.aiKey != null) "AI rows are on" else "Add AI rows (optional)", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Your Daily Dose works without it. With a free Gemini key, a few rows each day are invented by AI from a short " +
                        "summary of your taste (never your full history). Get a key at aistudio.google.com/app/apikey, then scan " +
                        "this code with your phone and paste it there. You can remove it the same way.",
                    color = Look.Muted, fontSize = 15.sp,
                )
                Spacer(Modifier.height(18.dp))
                Pill("Done", onClick = onClose)
            }
            Spacer(Modifier.width(24.dp))
            qr?.let { Image(it, null, Modifier.size(170.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(6.dp)) }
        }
    }
}
