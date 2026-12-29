package com.nuvio.tv.core.player

import android.content.Context
import android.media.MediaCodecList
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import com.nuvio.tv.core.debrid.DirectDebridStreamFilter.StreamFacts
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.domain.model.DebridStreamAudioTag
import com.nuvio.tv.domain.model.DebridStreamQuality

/**
 * Whether this device can play a source's sound, read from the source's name, for the best-quality order
 * ([StreamQualityRank], [DeviceMatchScore]). Nuvio's own decoder plays every format here unless Decoder Priority is
 * Device Decoders Only; the TV or receiver taking it as it is, or the box decoding it, is still better.
 */
internal object SoundSupport {
    /** [DIRECT]: the output or the box takes it. [DECODED]: Nuvio has to decode it. [SILENT]: nothing here can. */
    enum class Fit { DIRECT, DECODED, SILENT }

    enum class Format(val mime: String, val encodings: List<Int>) {
        TRUEHD("audio/true-hd", listOf(C.ENCODING_DOLBY_TRUEHD)),
        DD_PLUS("audio/eac3", listOf(C.ENCODING_E_AC3, C.ENCODING_E_AC3_JOC)),
        DD("audio/ac3", listOf(C.ENCODING_AC3)),
        // An output that takes plain DTS plays the plain part of DTS-HD and DTS:X.
        DTS("audio/vnd.dts", listOf(C.ENCODING_DTS, C.ENCODING_DTS_HD, C.ENCODING_DTS_UHD_P2))
    }

    private const val REREAD_MS = 60_000L

    @Volatile private var appContext: Context? = null
    @Volatile private var appDecodes = true
    @Volatile private var output: Pair<Long, Set<Format>>? = null

    private val boxDecodes: Set<Format> by lazy {
        runCatching {
            val types = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { !it.isEncoder }.flatMapTo(HashSet()) { info -> info.supportedTypes.map { it.lowercase() } }
            Format.entries.filterTo(HashSet()) { it.mime in types }
        }.getOrDefault(emptySet())
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** Follows Decoder Priority and the player in use: MPV and other apps bring their own decoders. */
    fun follow(settings: PlayerSettings) {
        appDecodes = settings.decoderPriority != 0 || settings.playerPreference == PlayerPreference.EXTERNAL ||
            settings.internalPlayerEngine == InternalPlayerEngine.MVP_PLAYER
    }

    /** Null when the name doesn't say, or before the app has set this up. */
    fun fit(facts: StreamFacts): Fit? = if (appContext == null) null else fit(facts, direct(), appDecodes)

    internal fun fit(facts: StreamFacts, direct: Set<Format>, appDecodes: Boolean): Fit? {
        val tags = facts.audioTags
        // Every box decodes these itself.
        if (tags.any { it == DebridStreamAudioTag.AAC || it == DebridStreamAudioTag.FLAC || it == DebridStreamAudioTag.OPUS }) return Fit.DIRECT
        val formats = formats(tags, facts.quality)
        return when {
            formats.isEmpty() -> null
            formats.any { it in direct } -> Fit.DIRECT
            appDecodes -> Fit.DECODED
            else -> Fit.SILENT
        }
    }

    private fun formats(tags: List<DebridStreamAudioTag>, quality: DebridStreamQuality): Set<Format> {
        val named = tags.mapNotNullTo(LinkedHashSet()) {
            when (it) {
                DebridStreamAudioTag.TRUEHD -> Format.TRUEHD
                DebridStreamAudioTag.DD_PLUS -> Format.DD_PLUS
                DebridStreamAudioTag.DD -> Format.DD
                DebridStreamAudioTag.DTS_X, DebridStreamAudioTag.DTS_HD_MA, DebridStreamAudioTag.DTS_HD,
                DebridStreamAudioTag.DTS_ES, DebridStreamAudioTag.DTS -> Format.DTS
                else -> null
            }
        }
        // "Atmos" alone: TrueHD on a disc, Dolby Digital Plus from a streaming service.
        if (named.isEmpty() && DebridStreamAudioTag.ATMOS in tags) {
            named += if (quality == DebridStreamQuality.BLURAY_REMUX || quality == DebridStreamQuality.BLURAY) Format.TRUEHD else Format.DD_PLUS
        }
        return named
    }

    /** What the box decodes and the TV, soundbar or headphones take now; read again after a minute, as they can change. */
    private fun direct(): Set<Format> {
        val now = SystemClock.elapsedRealtime()
        output?.let { (at, formats) -> if (now - at < REREAD_MS) return formats }
        return (boxDecodes + outputTakes()).also { output = now to it }
    }

    @OptIn(UnstableApi::class)
    private fun outputTakes(): Set<Format> = runCatching {
        val context = appContext ?: return emptySet()
        val takes = AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
        Format.entries.filterTo(HashSet()) { format -> format.encodings.any(takes::supportsEncoding) }
    }.getOrDefault(emptySet())
}
