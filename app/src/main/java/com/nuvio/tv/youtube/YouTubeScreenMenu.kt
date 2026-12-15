package com.nuvio.tv.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioDialog

@Composable
internal fun YouTubeItemMenuDialog(
    menu: YtItemMenu,
    onClose: () -> Unit,
    onOpenChannel: () -> Unit,
    onOpenItem: () -> Unit,
    onToggleSubscribe: () -> Unit,
    onTogglePlaylist: (YtPlaylistRow) -> Unit,
    onNewPlaylist: (String) -> Unit,
    onTogglePinned: () -> Unit,
    onDeletePlaylist: () -> Unit,
    onNotInterested: () -> Unit,
    onBlockChannel: () -> Unit,
    onRemoveFromPlaylist: () -> Unit
) {
    val menuKey = menu.item.videoId ?: menu.item.channelId ?: menu.item.title
    var showPlaylists by remember(menuKey) { mutableStateOf(false) }
    var creatingPlaylist by remember(menuKey) { mutableStateOf(false) }
    var confirmingDelete by remember(menuKey) { mutableStateOf(false) }
    var newPlaylistName by remember(menuKey) { mutableStateOf("") }
    val firstRow = remember { FocusRequester() }
    val nameFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(menuKey, creatingPlaylist) {
        kotlinx.coroutines.yield()
        if (creatingPlaylist) {
            runCatching { nameFocus.requestFocus() }
            keyboard?.show()
        } else {
            runCatching { firstRow.requestFocus() }
        }
    }
    val isVideo = menu.item.kind == YtKind.VIDEO
    val isChannel = menu.item.kind == YtKind.CHANNEL
    val hasChannel = menu.item.channelId != null

    if (creatingPlaylist) {
        BackHandler {
            creatingPlaylist = false
            newPlaylistName = ""
            keyboard?.hide()
        }
    }
    if (confirmingDelete) {
        BackHandler { confirmingDelete = false }
    }

    fun create() {
        if (newPlaylistName.isBlank()) return
        onNewPlaylist(newPlaylistName)
        creatingPlaylist = false
        newPlaylistName = ""
        keyboard?.hide()
    }

    NuvioDialog(
        onDismiss = onClose,
        title = if (creatingPlaylist) stringResource(R.string.onetube_new_playlist) else menu.item.title,
        subtitle = when {
            creatingPlaylist -> stringResource(R.string.onetube_video_added)
            // A channel card's own title is its channel name; videos carry the author.
            menu.item.kind == YtKind.CHANNEL ->
                menu.item.author?.takeIf { it.isNotBlank() } ?: menu.item.title
            else -> menu.item.author
        },
        width = 480.dp
    ) {
        if (creatingPlaylist) {
            OutlinedTextField(
                value = newPlaylistName,
                onValueChange = { newPlaylistName = it },
                singleLine = true,
                label = { Text(stringResource(R.string.onetube_playlist_name)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { create() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color.White,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.Gray,
                    focusedLabelColor = Color.White,
                    unfocusedLabelColor = Color.Gray
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(nameFocus)
            )
            MenuRow(stringResource(R.string.onetube_save_to_new_playlist), enabled = newPlaylistName.isNotBlank() && !menu.busy) { create() }
            MenuRow(stringResource(R.string.action_cancel)) {
                creatingPlaylist = false
                newPlaylistName = ""
                keyboard?.hide()
            }
        } else if (confirmingDelete) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    stringResource(R.string.onetube_delete_video_confirm, menu.item.title),
                    color = Color.White,
                    fontSize = 14.sp
                )
                MenuRow(stringResource(R.string.onetube_delete_playlist), firstRow, enabled = !menu.busy, onClick = onDeletePlaylist)
                MenuRow(stringResource(R.string.action_cancel)) { confirmingDelete = false }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isVideo && !hasChannel && menu.loadingChannel) {
                    Text(stringResource(R.string.onetube_looking_up_channel), color = Color.Gray, fontSize = 14.sp)
                }
                if (isVideo && hasChannel) {
                    MenuRow(stringResource(R.string.onetube_open_channel), firstRow, onClick = onOpenChannel)
                }
                if (menu.item.kind == YtKind.CHANNEL) {
                    MenuRow(stringResource(R.string.onetube_open_channel), firstRow, onClick = onOpenItem)
                }
                if (menu.item.kind == YtKind.PLAYLIST) {
                    MenuRow(stringResource(R.string.onetube_open_playlist), firstRow, onClick = onOpenItem)
                    MenuRow(
                        if (menu.pinned) stringResource(R.string.onetube_unpin) else stringResource(R.string.onetube_pin),
                        enabled = !menu.busy,
                        onClick = onTogglePinned
                    )
                    MenuRow(stringResource(R.string.onetube_delete_playlist), enabled = !menu.busy) { confirmingDelete = true }
                }
                if ((isVideo || isChannel) && hasChannel && menu.subscribed != null) {
                    MenuRow(
                        if (menu.subscribed == true) stringResource(R.string.onetube_unsubscribe) else stringResource(R.string.onetube_subscribe),
                        enabled = !menu.busy,
                        onClick = onToggleSubscribe
                    )
                }
                if (isVideo) {
                    when {
                        menu.loadingPlaylists -> Text(stringResource(R.string.onetube_loading_playlists), color = Color.Gray, fontSize = 14.sp)
                        menu.playlists != null -> {
                            MenuRow(
                                if (showPlaylists) stringResource(R.string.onetube_hide_playlists) else stringResource(R.string.onetube_add_to_playlist),
                                enabled = !menu.busy
                            ) { showPlaylists = !showPlaylists }
                            if (showPlaylists) {
                                menu.playlists.forEach { row ->
                                    MenuRow(
                                        (if (row.contains) "✓  " else "   ") + row.title,
                                        enabled = !menu.busy
                                    ) { onTogglePlaylist(row) }
                                }
                            }
                            MenuRow(stringResource(R.string.onetube_new_playlist), enabled = !menu.busy) {
                                creatingPlaylist = true
                            }
                        }
                    }
                }
                if ((isVideo || isChannel) && hasChannel) {
                    MenuRow(stringResource(R.string.onetube_block_channel), enabled = !menu.busy, onClick = onBlockChannel)
                }
                if (isVideo && menu.playlistId != null && menu.signedIn) {
                    MenuRow(stringResource(R.string.onetube_remove_from_this_playlist), enabled = !menu.busy, onClick = onRemoveFromPlaylist)
                }
                if (isVideo) {
                    MenuRow(stringResource(R.string.onetube_not_interested), enabled = !menu.busy, onClick = onNotInterested)
                }
            }
        }
        menu.message?.let {
            Text(it, color = Color(0xFFFF9A9A), fontSize = 13.sp)
        }
    }
}

@Composable
private fun MenuRow(
    label: String,
    focusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // Whether the OK press currently ending began while this row had focus.
    var pressedHere by remember { mutableStateOf(false) }
    Text(
        label,
        color = if (enabled) Color.White else Color.Gray,
        fontSize = 16.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color(0xFF34343A) else Color.Transparent)
            .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) pressedHere = false
            }
            // The OK press that opened this menu was already down when the row took focus.
            // Swallow that release so it cannot activate the row.
            .onPreviewKeyEvent { e ->
                val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isOk) return@onPreviewKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount == 0) pressedHere = true
                        false
                    }
                    KeyEventType.KeyUp -> {
                        val beganHere = pressedHere
                        pressedHere = false
                        !beganHere
                    }
                    else -> false
                }
            }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    )
}
