package com.nuvio.tv.ui.screens.player.iec

import android.content.Context
import android.media.AudioDescriptor
import android.media.AudioDeviceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioCapabilities
import com.nuvio.tv.ui.screens.player.AudioOutputRouteDetector

/** Which lossless bitstreams the TV or receiver on the output can decode. */
internal data class IecReceiverFormats(val trueHd: Boolean, val dtsHd: Boolean) {

    fun takes(mimeType: String?): Boolean = if (mimeType == MimeTypes.AUDIO_TRUEHD) trueHd else dtsHd

    companion object {
        private const val EDID_DTS_HD = 11
        private const val EDID_MAT = 12

        /**
         * [edidFormats] is what the receiver itself lists, which counts even where Android can't send the format on its
         * own. Without that list, Android's own [supportsEncoding] decides, so an unknown output gets decoded sound.
         */
        fun from(edidFormats: Set<Int>, supportsEncoding: (Int) -> Boolean): IecReceiverFormats =
            if (edidFormats.isNotEmpty()) {
                IecReceiverFormats(trueHd = EDID_MAT in edidFormats, dtsHd = EDID_DTS_HD in edidFormats)
            } else {
                IecReceiverFormats(
                    trueHd = supportsEncoding(C.ENCODING_DOLBY_TRUEHD),
                    dtsHd = supportsEncoding(C.ENCODING_DTS_HD) || supportsEncoding(C.ENCODING_DTS_UHD_P2)
                )
            }

        /** The audio format code of one EDID short audio descriptor, or null when it is not one. */
        fun edidFormat(descriptor: ByteArray): Int? =
            if (descriptor.size == 3) (descriptor[0].toInt() ushr 3) and 0x0F else null
    }
}

/**
 * An IEC 61937 track opens on many outputs that can't decode what is inside it, and such a stream plays without sound.
 * This reads what the output's receiver decodes, at most once a second.
 */
internal class IecReceiverReader(
    private val read: () -> IecReceiverFormats,
    private val now: () -> Long = SystemClock::elapsedRealtime
) {
    constructor(context: Context) : this({ readFormats(context) })

    private var last: IecReceiverFormats? = null
    private var readAt = 0L

    @Synchronized
    fun takes(mimeType: String?): Boolean {
        val at = now()
        val known = last?.takeIf { at - readAt < REREAD_MS }
        val formats = known ?: read().also {
            if (it != last) Log.i("IecPassthrough", "receiver decodes $it")
            last = it
            readAt = at
        }
        return formats.takes(mimeType)
    }

    private companion object {
        const val REREAD_MS = 1_000L

        fun readFormats(context: Context): IecReceiverFormats {
            val capabilities = runCatching {
                AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
            }.getOrNull()
            return IecReceiverFormats.from(edidFormats(AudioOutputRouteDetector.mediaOutputDevice(context))) {
                capabilities?.supportsEncoding(it) == true
            }
        }

        fun edidFormats(device: AudioDeviceInfo?): Set<Int> {
            if (device == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptySet()
            return runCatching {
                device.audioDescriptors
                    .filter { it.standard == AudioDescriptor.STANDARD_EDID }
                    .mapNotNull { IecReceiverFormats.edidFormat(it.descriptor) }
                    .toSet()
            }.getOrDefault(emptySet())
        }
    }
}
