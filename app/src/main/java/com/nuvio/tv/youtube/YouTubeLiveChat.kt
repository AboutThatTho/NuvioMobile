package com.nuvio.tv.youtube

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.liskovsoft.mediaserviceinterfaces.data.ChatItem
import com.liskovsoft.youtubeapi.community.YouTubeCommunity
import com.nuvio.tv.R
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The live chat of a live stream: following it, and writing in it. Drawn over the video by YouTubeChatOverlay, and on an
 * upright phone by NuTubeChatSheet.
 */

data class YtChatLine(val id: String, val author: String, val message: String, val photo: String? = null)

/** The newest messages of a chat, newest last, each once: after a lost connection YouTube sends the last ones again. */
internal class NuTubeChatLines {
    private val _lines = MutableStateFlow<List<YtChatLine>>(emptyList())
    val lines: StateFlow<List<YtChatLine>> = _lines.asStateFlow()
    private val seen = LinkedHashSet<String>()
    private var unnamed = 0

    @Synchronized
    fun add(line: YtChatLine) {
        if (line.message.isBlank()) return
        val id = line.id.ifEmpty { "unnamed ${unnamed++}" } // theme-check: ok: a list key
        if (!seen.add(id)) return
        if (seen.size > REMEMBERED) seen.remove(seen.first())
        _lines.update { (it + line.copy(id = id)).takeLast(KEPT) }
    }

    @Synchronized
    fun clear() {
        seen.clear()
        _lines.value = emptyList()
    }

    companion object {
        /** How far back you can scroll. */
        const val KEPT = 200
        private const val REMEMBERED = 1_000
    }
}

private fun ChatItem.toLine() = YtChatLine(id.orEmpty(), authorName.orEmpty(), message.orEmpty(), authorPhoto)

/** Starts following the live chat of a live stream. Messages arrive in [YouTubePlayerViewModel.chat]. */
fun YouTubePlayerViewModel.startChat() {
    val key = _state.value.info?.liveChatKey ?: return
    if (chatSubscription?.isDisposed == false) return
    chatSubscription = service.liveChatService.openLiveChatObserve(key)
        .subscribeOn(Schedulers.io())
        .subscribe({ liveChat.add(it.toLine()) }, { Log.w(YouTubePlayerViewModel.TAG, "live chat ended", it) })
}

fun YouTubePlayerViewModel.stopChat() {
    chatSubscription?.dispose()
    chatSubscription = null
}

/**
 * Sends [words] to the live chat as you. It shows in the chat once YouTube gives it back; then [onDone]. Otherwise a line
 * says it didn't go through. It is never sent again by itself.
 */
fun YouTubePlayerViewModel.sendChat(words: String, onDone: () -> Unit) {
    val s = _state.value
    val info = s.info ?: return
    val said = words.trim()
    if (said.isEmpty() || s.posting) return
    if (!s.signedIn) {
        _state.update { it.copy(message = text(R.string.nutube_sign_in_first)) }
        return
    }
    val channel = info.channelId
    if (channel == null) {
        _state.update { it.copy(message = text(R.string.nutube_chat_send_failed)) }
        return
    }
    _state.update { it.copy(posting = true, message = null) }
    viewModelScope.launch {
        val result = withContext(Dispatchers.IO) { runCatching { YouTubeCommunity.chat(info.videoId, channel, said).toLine() } }
        result.onFailure { Log.w(YouTubePlayerViewModel.TAG, "chat message not sent", it) }
        _state.update { it.copy(posting = false, message = if (result.isFailure) text(R.string.nutube_chat_send_failed) else null) }
        result.onSuccess { mine ->
            if (_state.value.info?.videoId == info.videoId) liveChat.add(mine)
            onDone()
        }
    }
}

/** The longest message YouTube's chat takes. */
internal const val CHAT_MESSAGE_LENGTH = 200
