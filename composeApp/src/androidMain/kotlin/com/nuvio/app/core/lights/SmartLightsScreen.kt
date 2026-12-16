package com.nuvio.app.core.lights

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val LightsBackground = Color(0xFF0B0D12)
private val LightsCard = Color(0xFF151922)
private val LightsAccent = Color(0xFFFFB547)
private val LightsMuted = Color(0xFF8E97A3)

@Composable
internal fun SmartLightsHost() {
    val open by SmartLights.open.collectAsState()
    if (open) {
        Dialog(onDismissRequest = { SmartLights.closeScreen() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            SmartLightsScreen(onClose = { SmartLights.closeScreen() })
        }
    }
}

@Composable
private fun SmartLightsScreen(onClose: () -> Unit) {
    val state by SmartLights.state.collectAsState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LightsBackground)
            .background(Brush.verticalGradient(listOf(LightsAccent.copy(alpha = if (state.live) 0.22f else 0.08f), Color.Transparent), endY = 700f))
            .systemBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClose).padding(8.dp),
                )
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = LightsAccent, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Room lights", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Lights around the TV follow the picture", color = LightsMuted, fontSize = 13.sp)
                }
                if (state.live) {
                    Text(
                        "LIVE",
                        color = Color.Black,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(LightsAccent).padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            state.busy?.let { label ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    CircularProgressIndicator(color = LightsAccent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(label, color = Color.White, fontSize = 13.sp)
                }
            }
            state.message?.let {
                Text(
                    it,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { SmartLights.clearMessage() }
                        .padding(12.dp),
                )
            }
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                FollowCard(state)
                Spacer(Modifier.height(12.dp))
                LightsCardSection(state)
                Spacer(Modifier.height(12.dp))
                SmartLifeCard(state)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(LightsCard)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) { content() }
}

@Composable
private fun FollowCard(state: SmartLights.State) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Follow the picture", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (state.live) "Following now. Lights go back to how they were when you stop."
                    else "Starts by itself when a video plays, and puts the lights back after.",
                    color = LightsMuted,
                    fontSize = 12.sp,
                )
            }
            Toggle(state.enabled) { SmartLights.setEnabled(!state.enabled) }
        }
        Spacer(Modifier.height(12.dp))
        Text("When", color = LightsMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmartLights.Mode.entries.forEach { mode -> Chip(mode.label, state.mode == mode) { SmartLights.setMode(mode) } }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Cinema dimming", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("Lights set to Room dim while it plays and come up a little on pause.", color = LightsMuted, fontSize = 12.sp)
            }
            Toggle(state.cinema) { SmartLights.setCinema(!state.cinema) }
        }
        Spacer(Modifier.height(12.dp))
        Text("Brightness · ${(state.brightness * 100).toInt()}%", color = LightsMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Slider(
            value = state.brightness,
            onValueChange = { SmartLights.setBrightness(it) },
            valueRange = 0.2f..1f,
            colors = SliderDefaults.colors(thumbColor = LightsAccent, activeTrackColor = LightsAccent),
        )
        Text(
            "Line up with the TV · " + if (state.delayMs == 0) "no delay" else "lights ${state.delayMs} ms later",
            color = LightsMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = state.delayMs.toFloat(),
            onValueChange = { SmartLights.setDelay(((it / 50).toInt() * 50)) },
            valueRange = 0f..1500f,
            colors = SliderDefaults.colors(thumbColor = LightsAccent, activeTrackColor = LightsAccent),
        )
        Text("If the lights change before the TV picture does, move this right.", color = LightsMuted.copy(alpha = 0.8f), fontSize = 11.sp)
    }
}

@Composable
private fun LightsCardSection(state: SmartLights.State) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Your lights", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Chip("Scan Wi-Fi", false) { SmartLights.scan() }
        }
        if (state.lights.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Tap Scan Wi-Fi to find WiZ lights. For Smart Life lights, connect your Tuya project below first.",
                color = LightsMuted,
                fontSize = 12.sp,
            )
        }
        state.lights.sortedBy { it.name }.forEach { light ->
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(light.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (if (light.kind == SmartLights.Kind.Wiz) "WiZ" else "Smart Life") + " · " +
                                if (light.reachable) "on Wi-Fi" else "not found on this Wi-Fi",
                            color = if (light.reachable) LightsMuted else Color(0xFFFF8A80),
                            fontSize = 12.sp,
                        )
                    }
                    Chip("Blink", false) { SmartLights.blink(light.key) }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Remove",
                        color = Color(0xFFFF8A80),
                        fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { SmartLights.forget(light.key) }.padding(6.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    SmartLights.Role.entries.forEach { role -> Chip(role.label, light.role == role) { SmartLights.setRole(light.key, role) } }
                }
            }
        }
    }
}

@Composable
private fun SmartLifeCard(state: SmartLights.State) {
    var accessId by remember { mutableStateOf(state.accessId) }
    var secret by remember { mutableStateOf("") }
    Card {
        Text("Smart Life lights", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(
            "Uses your free Tuya developer project once, to find your Smart Life lights and their keys. After that, Nuvio talks to them straight over your Wi-Fi. The Secret isn't saved.",
            color = LightsMuted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))
        Text("Data centre (match your Smart Life region)", color = LightsMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            TuyaCloud.Region.entries.forEach { region -> Chip(region.label, state.region == region) { SmartLights.setRegion(region) } }
        }
        Spacer(Modifier.height(10.dp))
        Field("Access ID", accessId, "From the project's Overview page", { accessId = it }, KeyboardType.Ascii)
        Spacer(Modifier.height(8.dp))
        Field("Access Secret", secret, "From the project's Overview page", { secret = it }, KeyboardType.Password, hidden = true)
        Spacer(Modifier.height(10.dp))
        val ready = accessId.isNotBlank() && secret.isNotBlank() && state.busy == null
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (ready) LightsAccent else LightsAccent.copy(alpha = 0.35f))
                .clickable(enabled = ready) {
                    SmartLights.connectTuya(accessId, secret)
                    secret = ""
                },
        ) {
            Text("Get my Smart Life lights", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Field(label: String, value: String, placeholder: String, onChange: (String) -> Unit, keyboard: KeyboardType, hidden: Boolean = false) {
    Text(label, color = LightsMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 14.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, color = LightsMuted.copy(alpha = 0.6f), fontSize = 14.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
            cursorBrush = SolidColor(LightsAccent),
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.Black else Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .widthIn(min = 0.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) LightsAccent else Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun Toggle(on: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        modifier = Modifier
            .width(46.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(50))
            .background(if (on) LightsAccent else Color.White.copy(alpha = 0.18f))
            .clickable(onClick = onClick)
            .padding(3.dp),
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White))
    }
}
