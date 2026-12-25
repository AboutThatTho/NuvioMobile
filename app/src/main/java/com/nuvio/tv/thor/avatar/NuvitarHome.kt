package com.nuvio.tv.thor.avatar

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation.NavHostController
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.thor.live.clockText
import com.nuvio.tv.thor.live.rememberNow
import com.nuvio.tv.thor.ui.redesign.Thor
import com.nuvio.tv.thor.ui.redesign.ThorButton
import com.nuvio.tv.thor.ui.redesign.ThorText
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.delay

private val Brass = Color(0xFFE9B864)

/** The Nuvio profile's own name, for "Ron's Cinema". */
@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
internal interface HomeDeps {
    fun profileManager(): com.nuvio.tv.core.profile.ProfileManager
}

/** Small per-profile room settings: the companion cat, for now. */
internal object HomeRoom {
    private fun prefs(context: Context) =
        context.getSharedPreferences("thor_home_p${com.nuvio.tv.core.profile.ActiveProfile.id}", Context.MODE_PRIVATE)
    fun pet(context: Context): Boolean = prefs(context).getBoolean("pet", true)
    fun setPet(context: Context, on: Boolean) = prefs(context).edit().putBoolean("pet", on).apply()
    /** The Manhattan loft behind you (off: Nuvio Launcher's own page, with your Nuvitar on a lit stage). */
    fun loft(context: Context): Boolean = prefs(context).getBoolean("loft", false)
    fun setLoft(context: Context, on: Boolean) = prefs(context).edit().putBoolean("loft", on).apply()
}

/**
 * Nuvitar Home, drawn as a Nuvio Launcher page: your name, level and title on the left with the party action (Start a
 * party, or Return to party in a session) and Studio, Collection and Cred Store; your Nuvitar close up on the right on a
 * lit stage. "Loft" puts the Manhattan screening room behind you instead, with Jax the tabby asleep on the cushion.
 */
@Composable
fun NuvitarHome(nav: NavHostController?, portrait: (@Composable BoxScope.(Avatar3DLook) -> Unit)? = null, nameOverride: String? = null) {
    val context = LocalContext.current
    val profile by AvatarStore.profile.collectAsState()
    val party by com.nuvio.tv.thor.chat.PartyChat.party.collectAsState()
    val drawsIn3d = rememberNuvitar3D()
    val name by produceState(nameOverride, nameOverride) {
        if (nameOverride != null) return@produceState
        value = runCatching {
            val pm = dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, HomeDeps::class.java).profileManager()
            pm.profiles.value.firstOrNull { it.id == pm.activeProfileId.value }?.name
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
    var pet by remember { mutableStateOf(HomeRoom.pet(context)) }
    var loft by remember { mutableStateOf(HomeRoom.loft(context)) }
    val accent = Thor.DoseAccent
    var collection by remember { mutableStateOf(false) }
    val lead = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { lead.requestFocus() } }
    val motion = rememberHomeMotion()
    val now = rememberNow(15_000L)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        if (loft) {
            Image(painterResource(R.drawable.nuvitar_loft), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            // Nuvio Launcher's page with a stage: a soft light in the theme's accent, and the floor it lands on.
            Box(Modifier.offset(x = w * 0.42f, y = h * 0.02f).size(w * 0.5f, h * 0.9f)
                .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.06f), Color.Transparent))))
            Box(Modifier.offset(x = w * 0.5f, y = h * 0.78f).size(w * 0.34f, h * 0.09f).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent))))
        }

        // Your Nuvitar, close up on the right; its hips land on the sofa around 66% across, 76% down.
        Box(Modifier.offset(x = w * 0.43f, y = h * 0.04f).width(w * 0.46f).height(h * 0.80f)) {
            // A soft contact shadow on the seat.
            Box(Modifier.align(Alignment.BottomCenter).offset(y = -h * 0.015f).width(w * 0.26f).height(h * 0.05f).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent))))
            val body = profile.body
            when {
                body != null && portrait != null -> portrait(body)
                body != null && drawsIn3d == true -> Avatar3DView(listOf(body), Modifier.fillMaxSize(), yaw = 0.35f, framing = Framing.Bust)
                profile.look != null -> Avatar(profile.look!!, Modifier.align(Alignment.BottomCenter).fillMaxHeight(0.92f).width(w * 0.3f), mood = AvatarMood.Happy)
                profile.face != null -> FacePortrait(profile.face!!, Modifier.align(Alignment.Center).size(h * 0.42f))
            }
        }
        if (loft && pet) Jax(motion, Modifier.offset(x = w * 0.75f, y = h * 0.665f).size(w * 0.16f, h * 0.15f))

        // In the loft, the left stays dark for the text.
        if (loft) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Thor.Ink.copy(alpha = 0.94f), 0.3f to Thor.Ink.copy(alpha = 0.7f), 0.46f to Color.Transparent)))

        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = Thor.PageX, end = Thor.PageX, top = Thor.PageTop), verticalAlignment = Alignment.CenterVertically) {
                ThorText(stringResource(R.string.thor_home_title), 34.sp, Color.White, FontWeight.Black)
                Spacer(Modifier.weight(1f))
                ThorButton(stringResource(R.string.thor_home_loft), icon = Icons.Default.Weekend, primary = loft, quiet = !loft) {
                    loft = !loft; HomeRoom.setLoft(context, loft)
                }
                if (loft) {
                    Spacer(Modifier.width(10.dp))
                    ThorButton(
                        stringResource(if (pet) R.string.thor_home_pet_on else R.string.thor_home_pet_off), icon = Icons.Default.Pets, quiet = true,
                    ) { pet = !pet; HomeRoom.setPet(context, pet) }
                }
                Spacer(Modifier.width(16.dp))
                ThorText(clockText(now), 19.sp, Color.White, FontWeight.SemiBold, tabular = true)
            }
            Column(Modifier.padding(start = Thor.PageX, top = h * 0.08f).widthIn(max = w * 0.52f)) {
                Text(
                    name?.let { stringResource(R.string.thor_home_cinema_of, it) } ?: stringResource(R.string.thor_home_cinema),
                    color = Color.White, fontSize = 54.sp, fontFamily = androidx.tv.material3.MaterialTheme.typography.bodyMedium.fontFamily, fontWeight = FontWeight.Black, lineHeight = 56.sp, maxLines = 2,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.thor_home_level_title, profile.level, AvatarStore.displayTitle(profile)),
                    color = accent, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, fontFamily = androidx.tv.material3.MaterialTheme.typography.bodyMedium.fontFamily, maxLines = 1,
                )
                Spacer(Modifier.height(10.dp))
                val from = AvatarStore.xpForLevel(profile.level)
                val to = AvatarStore.xpForLevel(profile.level + 1)
                val progress = if (to > from) ((profile.xp - from).toFloat() / (to - from)).coerceIn(0f, 1f) else 0f
                Box(
                    Modifier.width(230.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.18f))
                        .semantics { contentDescription = "${(progress * 100).toInt()}% to level ${profile.level + 1}" },
                ) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(accent))
                }
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val active = party
                    ThorButton(
                        stringResource(if (active != null) R.string.thor_home_return_party else R.string.thor_home_start_party),
                        icon = Icons.Default.PlayArrow, primary = true, modifier = Modifier.focusRequester(lead),
                    ) {
                        // The existing Watch Together flow: start one, or go back to the one you're in.
                        nav?.navigate(Screen.WatchParty.createRoute(active?.code.orEmpty()))
                    }
                    if (profile.body == null && profile.look == null) {
                        ThorButton(stringResource(R.string.thor_home_make)) { AvatarStore.studioOpen.value = true }
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Studio, Collection, Cred Store: the launcher's buttons, under the main one.
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThorButton(stringResource(R.string.thor_home_studio), icon = Icons.Default.Checkroom) { AvatarStore.studioStart.value = null; AvatarStore.studioOpen.value = true }
                    ThorButton(stringResource(R.string.thor_home_collection), icon = Icons.Default.Layers) { collection = true }
                    ThorButton(stringResource(R.string.thor_home_store), icon = Icons.Default.Toll) { AvatarStore.studioStart.value = "Store"; AvatarStore.studioOpen.value = true }
                }
                // The Wii Fit way: a line about you, not a stats page.
                val lately = listOfNotNull(
                    (profile.minutes / 60).takeIf { it > 0 }?.let { "$it h watched" },
                    profile.episodes.takeIf { it > 0 }?.let { "$it episodes" },
                    profile.movies.takeIf { it > 0 }?.let { "$it movies" },
                    profile.streakDays.takeIf { it > 1 }?.let { "$it-day streak" },
                )
                if (lately.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    ThorText(lately.joinToString("  ·  "), 15.sp, Thor.Muted, FontWeight.Medium)
                }
                // Everyone else at home, as their Nuvitars, the way a Wii shows the family's Miis.
                val household by produceState(emptyList<Pair<String, Int>>(), profile.face) {
                    value = runCatching {
                        val pm = dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, HomeDeps::class.java).profileManager()
                        pm.profiles.value.filter { it.id != pm.activeProfileId.value }.map { it.name to it.id }
                    }.getOrDefault(emptyList())
                }
                val others = remember(household) { household.mapNotNull { (who, id) -> NuvitarFaces.faceOf(context, id)?.let { Triple(who, id, it) } } }
                if (others.isNotEmpty()) {
                    Spacer(Modifier.height(26.dp))
                    ThorText(stringResource(R.string.thor_home_household), 13.sp, accent, FontWeight.Bold, tracking = 2.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        others.take(5).forEach { (who, id, face) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                NuvitarFaces.decode(face)?.let { NuvitarHead(it, 52.dp, ring = Thor.Line) }
                                Spacer(Modifier.height(6.dp))
                                ThorText(who, 13.sp, Color.White, FontWeight.SemiBold)
                                ThorText("Lv ${NuvitarFaces.levelOf(context, id)}", 11.sp, accent, FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(collection, enter = fadeIn(), exit = fadeOut()) {
            BackHandler { collection = false }
            Box(Modifier.fillMaxSize().background(Thor.Ink.copy(alpha = 0.9f)).padding(horizontal = Thor.PageX, vertical = 24.dp)) {
                AvatarProfileContent(null, showAvatar = false)
            }
        }
    }
}

/** The head shot saved with the look (a small JPEG), in a circle. */
@Composable
private fun FacePortrait(face: String, modifier: Modifier) {
    val bmp = remember(face) {
        runCatching {
            val bytes = android.util.Base64.decode(face, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    bmp?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.clip(CircleShape)) }
}

/** Decorative motion only while the room is on screen and the system allows animations. */
@Composable
private fun rememberHomeMotion(): Boolean {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val scale = remember { runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) }
    return lifecycle.isAtLeast(Lifecycle.State.RESUMED) && scale > 0f
}

/**
 * Jax, a grey tabby asleep on the cushion, drawn: curled up, tail around the paws, breathing slowly, with an ear
 * that flicks now and then. Still when motion is off.
 */
@Composable
private fun Jax(motion: Boolean, modifier: Modifier) {
    val breath = remember { Animatable(0f) }
    val ear = remember { Animatable(0f) }
    LaunchedEffect(motion) {
        if (!motion) { breath.snapTo(0f); return@LaunchedEffect }
        while (true) {
            breath.animateTo(1f, tween(1_900, easing = FastOutSlowInEasing))
            breath.animateTo(0f, tween(2_300, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(motion) {
        if (!motion) { ear.snapTo(0f); return@LaunchedEffect }
        while (true) {
            delay(6_000L + (System.nanoTime() % 5_000L))
            ear.animateTo(1f, tween(90, easing = LinearEasing))
            ear.animateTo(0f, tween(160, easing = LinearEasing))
            ear.animateTo(0.6f, tween(80, easing = LinearEasing))
            ear.animateTo(0f, tween(140, easing = LinearEasing))
        }
    }
    Canvas(modifier.semantics { contentDescription = "Jax the cat, asleep" }) { drawCat(breath.value, ear.value) }
}

private fun DrawScope.drawCat(breath: Float, ear: Float) {
    val w = size.width
    val h = size.height
    val fur = Color(0xFF8E939B)
    val furDark = Color(0xFF5D6168)
    val furLight = Color(0xFFC9CDD2)
    val stripe = Color(0xFF4A4E55)
    // Shadow on the cushion.
    drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), center = Offset(w * 0.5f, h * 0.92f), radius = w * 0.5f), topLeft = Offset(w * 0.02f, h * 0.78f), size = Size(w * 0.96f, h * 0.24f))
    // Body: a loaf that rises a little with each breath.
    scale(1f, 1f + 0.035f * breath, pivot = Offset(w * 0.55f, h * 0.9f)) {
        drawOval(Brush.verticalGradient(listOf(furLight, fur, furDark), startY = h * 0.18f, endY = h * 0.95f), topLeft = Offset(w * 0.2f, h * 0.22f), size = Size(w * 0.78f, h * 0.72f))
        for (i in 0 until 5) {
            val x = w * (0.36f + i * 0.11f)
            drawArc(stripe.copy(alpha = 0.55f), 200f, 110f, false, topLeft = Offset(x - w * 0.06f, h * 0.26f), size = Size(w * 0.12f, h * 0.42f), style = Stroke(w * 0.022f, cap = StrokeCap.Round))
        }
    }
    // Tail wrapped round the front.
    val tail = Path().apply {
        moveTo(w * 0.92f, h * 0.78f)
        cubicTo(w * 0.86f, h * 1.0f, w * 0.38f, h * 1.0f, w * 0.2f, h * 0.84f)
    }
    drawPath(tail, furDark, style = Stroke(w * 0.07f, cap = StrokeCap.Round))
    drawPath(tail, fur, style = Stroke(w * 0.045f, cap = StrokeCap.Round))
    // Head resting on the paws, on the left.
    val head = Offset(w * 0.2f, h * 0.6f)
    val r = h * 0.26f
    // Ears (the far one flicks).
    fun earAt(base: Offset, tilt: Float) {
        rotate(tilt, base) {
            val p = Path().apply {
                moveTo(base.x - r * 0.42f, base.y)
                lineTo(base.x - r * 0.05f, base.y - r * 0.85f)
                lineTo(base.x + r * 0.38f, base.y)
                close()
            }
            drawPath(p, furDark)
            val inner = Path().apply {
                moveTo(base.x - r * 0.22f, base.y - r * 0.05f)
                lineTo(base.x - r * 0.06f, base.y - r * 0.55f)
                lineTo(base.x + r * 0.16f, base.y - r * 0.05f)
                close()
            }
            drawPath(inner, Color(0xFFC9A0A0))
        }
    }
    earAt(Offset(head.x - r * 0.45f, head.y - r * 0.55f), -18f)
    earAt(Offset(head.x + r * 0.45f, head.y - r * 0.6f), 14f + 22f * ear)
    drawCircle(Brush.radialGradient(listOf(furLight, fur), center = head + Offset(-r * 0.2f, -r * 0.3f), radius = r * 1.3f), radius = r, center = head)
    // Forehead stripes.
    for (i in -1..1) drawLine(stripe.copy(alpha = 0.7f), head + Offset(i * r * 0.22f, -r * 0.92f), head + Offset(i * r * 0.16f, -r * 0.55f), strokeWidth = r * 0.09f, cap = StrokeCap.Round)
    // Closed eyes, nose, a whisker or two.
    drawArc(Color(0xFF2B2D31), 20f, 140f, false, topLeft = head + Offset(-r * 0.62f, -r * 0.18f), size = Size(r * 0.44f, r * 0.26f), style = Stroke(r * 0.07f, cap = StrokeCap.Round))
    drawArc(Color(0xFF2B2D31), 20f, 140f, false, topLeft = head + Offset(r * 0.16f, -r * 0.18f), size = Size(r * 0.44f, r * 0.26f), style = Stroke(r * 0.07f, cap = StrokeCap.Round))
    drawCircle(Color(0xFFD48C95), radius = r * 0.09f, center = head + Offset(0f, r * 0.22f))
    drawLine(Color.White.copy(alpha = 0.5f), head + Offset(-r * 0.3f, r * 0.3f), head + Offset(-r * 1.05f, r * 0.22f), strokeWidth = r * 0.03f)
    drawLine(Color.White.copy(alpha = 0.5f), head + Offset(r * 0.3f, r * 0.3f), head + Offset(r * 1.05f, r * 0.24f), strokeWidth = r * 0.03f)
    // Front paws under the chin.
    drawOval(furLight, topLeft = head + Offset(-r * 0.55f, r * 0.62f), size = Size(r * 0.5f, r * 0.3f))
    drawOval(furLight, topLeft = head + Offset(r * 0.05f, r * 0.66f), size = Size(r * 0.5f, r * 0.3f))
}
