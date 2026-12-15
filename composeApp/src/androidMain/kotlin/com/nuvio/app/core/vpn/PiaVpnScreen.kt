package com.nuvio.app.core.vpn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val PiaGreen = Color(0xFF4BB543)
private val PiaBackground = Color(0xFF080B0E)
private val PiaCard = Color(0xFF12171C)
private val PiaMuted = Color(0xFF8E979F)

/** Shows the PIA screen whenever it's asked for, from anywhere in the app. */
@Composable
internal fun PiaVpnHost() {
    val open by PiaVpn.open.collectAsState()
    if (open) PiaVpnDialog(onClose = { PiaVpn.closeScreen() })
}

/** Private Internet Access: sign in, pick a region, connect. Full screen over the settings. */
@Composable
internal fun PiaVpnDialog(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PiaVpnScreen(onClose)
    }
}

@Composable
private fun PiaVpnScreen(onClose: () -> Unit) {
    val ui by PiaVpn.ui.collectAsState()
    LaunchedEffect(ui.signedIn) {
        PiaVpn.refresh()
        if (ui.signedIn && ui.regions.isEmpty()) PiaVpn.loadRegions()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PiaBackground)
            .background(Brush.verticalGradient(listOf(PiaGreen.copy(alpha = if (ui.active) 0.22f else 0.08f), Color.Transparent), endY = 700f))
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
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = PiaGreen, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Private Internet Access", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (ui.signedIn) "Signed in as ${ui.username}" else "Sign in with your PIA account",
                        color = PiaMuted,
                        fontSize = 13.sp,
                    )
                }
                StatusPill(ui)
            }
            Spacer(Modifier.height(14.dp))
            if (!ui.signedIn) SignIn(ui) else SignedIn(ui)
        }
    }
}

@Composable
private fun StatusPill(ui: PiaVpn.Ui) {
    val (label, color) = when {
        ui.busy -> "Working…" to Color(0xFFFFC107)
        ui.active -> "On" to PiaGreen
        else -> "Off" to PiaMuted
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SignIn(ui: PiaVpn.Ui) {
    var user by remember { mutableStateOf(ui.username) }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .clip(RoundedCornerShape(24.dp))
                .background(PiaCard)
                .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(24.dp))
                .padding(22.dp),
        ) {
            Field("PIA username", user, "p1234567", onChange = { user = it }, keyboard = KeyboardType.Ascii)
            Spacer(Modifier.height(12.dp))
            Field(
                "Password",
                password,
                "Password",
                onChange = { password = it },
                keyboard = KeyboardType.Password,
                hidden = !show,
                trailing = {
                    Icon(
                        if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (show) "Hide password" else "Show password",
                        tint = PiaMuted,
                        modifier = Modifier.size(32.dp).clip(CircleShape).clickable { show = !show }.padding(6.dp),
                    )
                },
            )
            ui.error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp)
            }
            Spacer(Modifier.height(16.dp))
            BigButton(if (ui.busy) "Signing in…" else "Sign in", PiaGreen, enabled = !ui.busy) { PiaVpn.signIn(user, password) }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = PiaMuted, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Your password is stored encrypted on this device and is only sent to PIA. " +
                        "Use your PIA username (it starts with p), not your email.",
                    color = PiaMuted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    placeholder: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardType,
    hidden: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Text(label, color = PiaMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 14.dp),
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = PiaMuted.copy(alpha = 0.6f), fontSize = 15.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(PiaGreen),
                visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun BigButton(label: String, color: Color, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) color else color.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Text(label, color = if (color == PiaGreen) Color.Black else Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SignedIn(ui: PiaVpn.Ui) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 640.dp
        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                ConnectionCard(ui, Modifier.weight(0.42f).fillMaxHeight())
                Spacer(Modifier.width(16.dp))
                RegionList(ui, Modifier.weight(0.58f).fillMaxHeight())
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                ConnectionCard(ui, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                RegionList(ui, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

@Composable
private fun ConnectionCard(ui: PiaVpn.Ui, modifier: Modifier) {
    val chosen = ui.regions.firstOrNull { it.id == ui.regionId }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(PiaCard)
            .border(1.dp, if (ui.active) PiaGreen.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.06f), RoundedCornerShape(24.dp))
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf((if (ui.active) PiaGreen else PiaMuted).copy(alpha = 0.35f), Color.Transparent))),
            ) {
                if (ui.busy) CircularProgressIndicator(color = PiaGreen, strokeWidth = 2.dp, modifier = Modifier.size(56.dp))
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = if (ui.active) PiaGreen else PiaMuted, modifier = Modifier.size(44.dp))
            }
        }
        Text(
            when {
                ui.active && ui.connectedRegion != null -> "Protected · ${ui.connectedRegion}"
                ui.active -> "Protected"
                else -> "Not connected"
            },
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            ui.status ?: if (ui.regionId == PiaVpn.AUTO) "Region: Auto (fastest)" else "Region: ${chosen?.let { "${it.flag} ${it.name}" } ?: ui.regionId}",
            color = PiaMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        ui.error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(14.dp))
        if (ui.active) {
            BigButton("Reconnect", PiaGreen, enabled = !ui.busy) { PiaAutoConnect.manualChange(); PiaVpn.connect() }
            Spacer(Modifier.height(8.dp))
            BigButton("Turn off", Color.White.copy(alpha = 0.12f), enabled = !ui.busy) { PiaAutoConnect.manualChange(); PiaVpn.disconnect() }
        } else {
            BigButton("Connect", PiaGreen, enabled = !ui.busy) { PiaAutoConnect.manualChange(); PiaVpn.connect() }
        }
        Spacer(Modifier.height(16.dp))
        Text("What goes through PIA", color = PiaMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        PiaVpn.Scope.entries.forEach { scope ->
            val selected = scope == ui.scope
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) PiaGreen.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { PiaVpn.chooseScope(scope) }
                    .padding(10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (selected) PiaGreen else PiaMuted, CircleShape),
                ) {
                    if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(PiaGreen))
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(scope.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(scope.blurb, color = PiaMuted, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        AutoConnectSection()
        Spacer(Modifier.height(14.dp))
        Text(
            "Sign out",
            color = Color(0xFFFF8A80),
            fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { PiaVpn.signOut() }.padding(8.dp),
        )
        Text(
            "PIA's connection is renewed automatically. Other VPNs: Settings → VPN profiles imports any WireGuard or OpenVPN config.",
            color = PiaMuted.copy(alpha = 0.8f),
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun RegionList(ui: PiaVpn.Ui, modifier: Modifier) {
    var query by remember { mutableStateOf("") }
    val shown = ui.regions.filter { query.isBlank() || it.name.contains(query, true) || it.country.equals(query.trim(), true) }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(PiaCard)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(24.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Region", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (ui.loadingRegions) {
                CircularProgressIndicator(color = PiaGreen, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = "Check speeds again",
                    tint = PiaMuted,
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable { PiaVpn.loadRegions() }.padding(6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 12.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = PiaMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("Search regions", color = PiaMuted, fontSize = 14.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = SolidColor(PiaGreen),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxSize()) {
            if (query.isBlank()) {
                item(key = "auto") {
                    RegionRow(
                        flag = "⚡",
                        name = "Auto · fastest region",
                        detail = ui.regions.filter { it.latencyMs != null && !it.virtual }.minByOrNull { it.latencyMs!! }?.let { "Now: ${it.name}" },
                        latency = null,
                        selected = ui.regionId == PiaVpn.AUTO,
                    ) { PiaVpn.chooseRegion(PiaVpn.AUTO) }
                }
            }
            items(shown, key = { it.id }) { region ->
                RegionRow(
                    flag = region.flag,
                    name = region.name,
                    detail = if (region.virtual) "Virtual location" else null,
                    latency = region.latencyMs,
                    selected = ui.regionId == region.id,
                ) { PiaVpn.chooseRegion(region.id) }
            }
            if (ui.regions.isEmpty() && !ui.loadingRegions) {
                item { Text("Couldn't load regions. Tap refresh to try again.", color = PiaMuted, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
            }
        }
    }
}

@Composable
private fun RegionRow(flag: String, name: String, detail: String?, latency: Int?, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) PiaGreen.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Text(flag, fontSize = 20.sp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, color = Color.White, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, color = PiaMuted, fontSize = 11.sp, maxLines = 1) }
        }
        latency?.let { ms ->
            val color = when {
                ms < 80 -> PiaGreen
                ms < 180 -> Color(0xFFFFC107)
                else -> Color(0xFFFF8A80)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
                Text("$ms ms", color = color, fontSize = 12.sp)
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Check, contentDescription = "Chosen", tint = PiaGreen, modifier = Modifier.size(18.dp))
        }
    }
}


@Composable
private fun AutoConnectSection() {
    val auto by PiaAutoConnect.state.collectAsState()
    val askPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { PiaAutoConnect.permissionChanged() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Auto-connect", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Turns PIA on and off by itself as you change networks.", color = PiaMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            Switch(on = auto.enabled) { PiaAutoConnect.setEnabled(!auto.enabled) }
        }
        if (!auto.enabled) return@Column
        Spacer(Modifier.height(10.dp))
        if (!auto.canSeeWifiName) {
            Text(
                "To tell your networks apart, Nuvio needs to see the Wi-Fi name. Android only shares it with apps allowed location access; Nuvio doesn't use your location.",
                color = PiaMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            BigButton("Allow Wi-Fi names", Color.White.copy(alpha = 0.12f)) {
                askPermission.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            Spacer(Modifier.height(10.dp))
        }
        val name = auto.wifiName
        when {
            name != null -> {
                Text("This network: $name", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                val rule = auto.rules[name]
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Always use PIA here", rule == PiaAutoConnect.Rule.Always) {
                        PiaAutoConnect.setRule(name, if (rule == PiaAutoConnect.Rule.Always) null else PiaAutoConnect.Rule.Always)
                    }
                    Chip("Never here", rule == PiaAutoConnect.Rule.Never) {
                        PiaAutoConnect.setRule(name, if (rule == PiaAutoConnect.Rule.Never) null else PiaAutoConnect.Rule.Never)
                    }
                }
            }
            auto.onWifi && auto.canSeeWifiName -> Text(
                "On Wi-Fi, but Android isn't sharing its name. Check that Location is turned on in the Thor's quick settings.",
                color = PiaMuted,
                fontSize = 12.sp,
            )
            !auto.onWifi -> Text("On mobile data or offline.", color = PiaMuted, fontSize = 12.sp)
        }
        val saved = auto.rules.filterKeys { it != name }
        if (saved.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Saved networks", color = PiaMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            saved.forEach { (network, rule) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(network, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(
                        if (rule == PiaAutoConnect.Rule.Always) "Always PIA" else "Never",
                        color = if (rule == PiaAutoConnect.Rule.Always) PiaGreen else PiaMuted,
                        fontSize = 12.sp,
                    )
                    Text(
                        "Remove",
                        color = Color(0xFFFF8A80),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 10.dp).clip(RoundedCornerShape(8.dp)).clickable { PiaAutoConnect.setRule(network, null) }.padding(6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Any other Wi-Fi", color = PiaMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PiaAutoConnect.Fallback.entries.forEach { option ->
                Chip(option.label, auto.otherWifi == option) { PiaAutoConnect.setOtherWifi(option) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Mobile data", color = PiaMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PiaAutoConnect.Fallback.entries.forEach { option ->
                Chip(option.label, auto.mobileData == option) { PiaAutoConnect.setMobileData(option) }
            }
        }
        auto.lastAction?.let {
            Spacer(Modifier.height(8.dp))
            Text("Last: $it", color = PiaMuted.copy(alpha = 0.8f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.Black else Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) PiaGreen else Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun Switch(on: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        modifier = Modifier
            .width(46.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(50))
            .background(if (on) PiaGreen else Color.White.copy(alpha = 0.18f))
            .clickable(onClick = onClick)
            .padding(3.dp),
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White))
    }
}
