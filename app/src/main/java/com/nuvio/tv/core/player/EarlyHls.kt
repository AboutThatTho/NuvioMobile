package com.nuvio.tv.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.UriUtil
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * The parts of an HLS video read ahead of Play ([EarlyVideo]): its playlists, keys and first pieces, each under its own
 * address. All of them together stay within [room].
 */
internal class EarlyHlsBytes(private val room: Long) {
    private val files = ConcurrentHashMap<String, EarlyVideoBytes>()

    fun of(address: String): EarlyVideoBytes? = files[address]
    fun size(): Long = files.values.sumOf { it.size() }
    fun isFull(): Boolean = size() >= room || files.values.any { it.isFull() }

    fun forget(address: String) { files.remove(address) }

    /** Where what is read from [address] is kept. */
    fun keep(address: String): EarlyVideoBytes = files.getOrPut(address) { EarlyVideoBytes(room - size()) }
}

/** Reads what the player asks for first: the playlists of the picture and sound it will choose, then their first pieces. */
@OptIn(UnstableApi::class)
internal class EarlyHlsReader(private val network: DataSource.Factory, private val bytes: EarlyHlsBytes) {

    /** Reads [amountMs] of video from [startMs] and says how much came. [lines] is the sharpest picture this device shows. */
    fun read(url: String, startMs: Long, amountMs: Long, lines: Int): Long {
        val first = playlist(url, HlsPlaylistParser())
        if (first is HlsMediaPlaylist) return pieces(first, startMs, amountMs)
        val main = first as? HlsMultivariantPlaylist ?: return 0L
        val picture = variantFor(main, lines) ?: return 0L
        // The player opens the first one of the list before it chooses.
        val opening = main.variants.first()
        val parser = HlsPlaylistParser(main, null)
        val sound = main.audios.filter { it.groupId == picture.audioGroupId && it.url != null }
            .let { group -> group.firstOrNull { it.format.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0 } ?: group.firstOrNull() }
        if (opening.url != picture.url) playlist(opening.url.toString(), parser)
        val pictures = playlist(picture.url.toString(), parser) as? HlsMediaPlaylist ?: return 0L
        // Sound of its own is small, and nothing plays before it is there.
        sound?.url?.let { address -> (playlist(address.toString(), parser) as? HlsMediaPlaylist)?.let { pieces(it, startMs, amountMs) } }
        return pieces(pictures, startMs, amountMs)
    }

    private fun playlist(address: String, parser: HlsPlaylistParser): Any {
        val (body, from) = file(address, 0L, C.LENGTH_UNSET.toLong(), keepBody = true)
        val playlist = parser.parse(from, body.inputStream())
        // A live one is asked for again and again: the player has to get the new one each time.
        if (playlist is HlsMediaPlaylist && !playlist.hasEndTag) bytes.forget(address)
        return playlist
    }

    /** Only of a video that is all there: a live playlist changes while it plays. */
    private fun pieces(playlist: HlsMediaPlaylist, startMs: Long, amountMs: Long): Long {
        if (!playlist.hasEndTag || playlist.segments.isEmpty()) return 0L
        val startUs = startMs * 1_000
        val at = playlist.segments.indexOfLast { it.relativeStartTimeUs <= startUs }.coerceAtLeast(0)
        val asked = HashSet<String>()
        var loadedUs = 0L
        for (piece in playlist.segments.drop(at)) {
            if (loadedUs >= amountMs * 1_000 || bytes.isFull() || Thread.currentThread().isInterrupted) break
            if (piece.hasGapTag) break
            piece.fullSegmentEncryptionKeyUri?.let { if (asked.add(it)) inside(playlist, it, 0L, C.LENGTH_UNSET.toLong()) }
            piece.initializationSegment?.let {
                if (asked.add("${it.url} ${it.byteRangeOffset}")) inside(playlist, it.url, it.byteRangeOffset, it.byteRangeLength)
            }
            if (!inside(playlist, piece.url, piece.byteRangeOffset, piece.byteRangeLength)) break
            // The first piece may begin well before the place it starts at.
            loadedUs += piece.durationUs - (startUs - piece.relativeStartTimeUs).coerceIn(0L, piece.durationUs)
        }
        return loadedUs / 1_000
    }

    private fun inside(playlist: HlsMediaPlaylist, address: String, offset: Long, length: Long): Boolean {
        val whole = UriUtil.resolve(playlist.baseUri, address)
        if (!whole.startsWith("http", ignoreCase = true)) return true
        return try {
            file(whole, offset, length, keepBody = false)
            true
        } catch (_: IOException) {
            // No more room, or a piece that didn't come: the player asks for the rest itself.
            false
        }
    }

    private fun file(address: String, offset: Long, length: Long, keepBody: Boolean): Pair<ByteArray, Uri> {
        val source = EarlyVideoRecorder(network.createDataSource(), bytes.keep(address))
        try {
            source.open(DataSpec.Builder().setUri(Uri.parse(address)).setPosition(offset).setLength(length).build())
            val from = source.uri ?: Uri.parse(address)
            val body = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            while (!Thread.currentThread().isInterrupted) {
                val n = source.read(buffer, 0, buffer.size)
                if (n == C.RESULT_END_OF_INPUT) break
                if (keepBody) body.write(buffer, 0, n)
            }
            return body.toByteArray() to from
        } finally {
            runCatching { source.close() }
        }
    }

    companion object {
        /** The player's first choice: it begins with 25 Mbit/s and keeps 30% spare. */
        private const val FIRST_CHOICE_BPS = 17_500_000

        /** The variant the player starts with. A wrong guess costs what was read, nothing else. */
        internal fun variantFor(main: HlsMultivariantPlaylist, lines: Int): HlsMultivariantPlaylist.Variant? {
            val pictures = main.variants.filter { it.format.height > 0 || MimeTypes.getVideoMediaMimeType(it.format.codecs) != null }
                .ifEmpty { main.variants }
            val shown = pictures.filter { it.format.height <= lines }.ifEmpty { pictures }
            return shown.filter { it.format.bitrate <= FIRST_CHOICE_BPS }.maxByOrNull { it.format.bitrate }
                ?: shown.minByOrNull { it.format.bitrate }
        }
    }
}

/** Gives the player each early file where there is one, and the network for everything else. */
@OptIn(UnstableApi::class)
internal class EarlyHlsSource(private val network: DataSource, private val bytes: EarlyHlsBytes) : DataSource {
    private var current: DataSource = network

    override fun addTransferListener(transferListener: TransferListener) = network.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val address = dataSpec.uri.toString()
        current = bytes.of(address)?.let { EarlyVideoSource(network, address, it) } ?: network
        return current.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = current.read(buffer, offset, length)
    override fun getUri(): Uri? = current.uri
    override fun getResponseHeaders(): Map<String, List<String>> = current.responseHeaders
    override fun close() = current.close()

    class Factory(private val network: DataSource.Factory, private val bytes: EarlyHlsBytes) : DataSource.Factory {
        override fun createDataSource(): DataSource = EarlyHlsSource(network.createDataSource(), bytes)
    }
}
