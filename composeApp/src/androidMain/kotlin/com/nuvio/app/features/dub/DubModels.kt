package com.nuvio.app.features.dub

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * The on-device models AI Dub needs, downloaded once (about 615 MB) from this app's own release
 * page, where they're kept exactly as their makers publish them (see NOTICE in the README):
 *  - Silero VAD: finds where people speak.
 *  - Whisper small (OpenAI, MIT): understands the speech and translates it to English.
 *  - 3D-Speaker ERes2Net: tells the voices apart.
 *  - GTCRN: cleans music and noise off a voice before it's copied.
 *  - Pocket TTS (Kyutai, CC-BY-4.0): speaks the English in the copied voice.
 */
internal object DubModels {
    private const val BASE = "https://github.com/AboutThatTho/NuvioMobile/releases/download/dub-models-v1/"

    data class Model(val name: String, val bytes: Long)

    val all = listOf(
        Model("silero_vad.onnx", 643_854),
        Model("whisper-small-encoder.int8.onnx", 112_442_483),
        Model("whisper-small-decoder.int8.onnx", 262_226_114),
        Model("whisper-small-tokens.txt", 816_730),
        Model("speaker-eres2net.onnx", 39_593_762),
        Model("gtcrn_simple.onnx", 535_638),
        Model("pocket-lm_flow.int8.onnx", 9_962_530),
        Model("pocket-lm_main.int8.onnx", 76_341_079),
        Model("pocket-encoder.onnx", 72_713_165),
        Model("pocket-decoder.int8.onnx", 22_693_618),
        Model("pocket-text_conditioner.onnx", 16_388_343),
        Model("pocket-vocab.json", 69_478),
        Model("pocket-token_scores.json", 123_616),
    )

    val totalBytes: Long = all.sumOf { it.bytes }

    fun dir(context: Context): File = File(context.filesDir, "dub-models").apply { mkdirs() }

    fun path(context: Context, name: String): String = File(dir(context), name).absolutePath

    fun ready(context: Context): Boolean = all.all { File(dir(context), it.name).length() == it.bytes }

    fun downloadedBytes(context: Context): Long = all.sumOf { model ->
        val done = File(dir(context), model.name)
        if (done.length() == model.bytes) model.bytes else File(dir(context), model.name + ".part").length()
    }

    /** Downloads what's missing, resuming partial files. [progress] gets bytes done of total. */
    fun download(context: Context, cancelled: () -> Boolean, progress: (Long, Long) -> Unit) {
        val folder = dir(context)
        for (model in all) {
            val target = File(folder, model.name)
            if (target.length() == model.bytes) continue
            val part = File(folder, model.name + ".part")
            if (part.length() > model.bytes) part.delete()
            var attempts = 0
            while (part.length() < model.bytes) {
                if (cancelled()) throw IOException("Cancelled")
                try {
                    fetch(BASE + model.name, part, model.bytes, cancelled) { progress(downloadedBytes(context), totalBytes) }
                } catch (error: IOException) {
                    if (cancelled() || ++attempts >= 4) throw error
                    Thread.sleep(2_000L * attempts)
                }
            }
            if (part.length() != model.bytes || !part.renameTo(target)) throw IOException("Couldn't save ${model.name}")
            progress(downloadedBytes(context), totalBytes)
        }
    }

    private fun fetch(url: String, part: File, total: Long, cancelled: () -> Boolean, tick: () -> Unit) {
        var address = URL(url)
        var connection: HttpURLConnection
        var redirects = 0
        val have = part.length()
        while (true) {
            connection = (address.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "NuvioThor/1.0")
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
            }
            val code = connection.responseCode
            if (code in 301..308) {
                val next = connection.getHeaderField("Location") ?: throw IOException("Bad redirect")
                connection.disconnect()
                address = URL(address, next)
                if (++redirects > 5) throw IOException("Too many redirects")
                continue
            }
            if (code != 200 && code != 206) throw IOException("HTTP $code")
            break
        }
        try {
            RandomAccessFile(part, "rw").use { file ->
                // A server that ignores the range sends everything again: start over.
                if (connection.responseCode == 200) file.setLength(0) else file.seek(have)
                connection.inputStream.use { input ->
                    val buffer = ByteArray(256 * 1024)
                    var sinceTick = 0L
                    while (true) {
                        if (cancelled()) throw IOException("Cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        file.write(buffer, 0, n)
                        sinceTick += n
                        if (sinceTick > 4_000_000L) {
                            sinceTick = 0
                            tick()
                        }
                        if (file.length() > total) throw IOException("Download larger than expected")
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    fun delete(context: Context) {
        dir(context).deleteRecursively()
    }
}
