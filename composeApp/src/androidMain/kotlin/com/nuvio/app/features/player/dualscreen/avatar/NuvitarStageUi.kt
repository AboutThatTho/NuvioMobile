package com.nuvio.app.features.player.dualscreen.avatar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow

/** The Thor's stage for the Watch Together room (kept between launches). */
object ThorStage {
    private const val KEY = "nuvitar_stage"
    val current = MutableStateFlow(NuvitarStages.DEFAULT)
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        com.nuvio.app.features.thor.ThorStore.get(KEY)?.let { current.value = NuvitarStages.of(it).id }
    }

    fun set(id: String) {
        current.value = NuvitarStages.of(id).id
        com.nuvio.app.features.thor.ThorStore.put(KEY, current.value)
    }
}

/** A stage picture filling its box, anchored to the floor. */
@Composable
fun StageBackdrop(stageId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(stageId) { NuvitarStages.bitmap(context, stageId)?.asImageBitmap() }
    if (bitmap != null) Image(bitmap, null, contentScale = ContentScale.Crop, alignment = Alignment.BottomCenter, modifier = modifier)
    else Box(modifier.background(Color(0xFFEEF2F6)))
}

/** Every stage as a tappable picture. */
@Composable
fun StageGrid(current: String, columns: Int = 3, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val unlocked = ThorAvatar.me.collectAsState().value?.unlocked.orEmpty()
    var hint by remember { mutableStateOf<String?>(null) }
    Column {
    hint?.let { Text(it, color = Color(0xFFF5C451), fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp)) }
    LazyVerticalGrid(GridCells.Fixed(columns), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(NuvitarStages.ALL) { st ->
            val thumb = remember(st.id) { NuvitarStages.bitmap(context, st.id, thumb = true)?.asImageBitmap() }
            val reward = NuvitarRewards.forStage(st.id)
            val open = NuvitarRewards.unlocked(reward, unlocked)
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(12.dp))
                    .border(3.dp, if (st.id == current) Color(0xFFF5C451) else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { if (open) { hint = null; onPick(st.id) } else hint = "\uD83D\uDD12 ${st.label}: ${NuvitarRewards.howToGet(reward!!)}" },
            ) {
                if (thumb != null) Image(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = if (open) 1f else 0.4f)
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))) {
                    Text((if (open) "" else "\uD83D\uDD12 ") + st.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                }
            }
        }
    }
    }
}

/** The stage picker as a panel over the room. */
@Composable
fun StageSheet(current: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable { onClose() }) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(Color(0xFF14171D)).clickable(enabled = false) {}.padding(14.dp),
        ) {
            Text("Stage", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(1.25f)) { StageGrid(current, onPick = onPick) }
            Text(
                "Done", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0xFFF5C451)).clickable { onClose() }.padding(vertical = 11.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
