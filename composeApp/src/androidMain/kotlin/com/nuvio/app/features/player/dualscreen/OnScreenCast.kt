package com.nuvio.app.features.player.dualscreen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.tensorflow.lite.Interpreter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "NuvioOnScreen"

/**
 * Who's on screen (experimental). Every couple of seconds, while the Info tab is open, the
 * video's picture is checked for faces on the Thor itself: MediaPipe's BlazeFace finds them,
 * Intel's face re-identification model turns each into a fingerprint, and those are compared
 * with fingerprints made from the cast's photos. Nothing leaves the device. It works best on
 * close-ups of live-action shows; it can't recognise animated characters.
 */
internal object OnScreenCast {
    data class Person(val name: String, val role: String?, val photo: String?, val similarity: Float)

    private val mutablePeople = MutableStateFlow<List<Person>>(emptyList())
    val people: StateFlow<List<Person>> = mutablePeople.asStateFlow()
    private val mutableStatus = MutableStateFlow("")
    val status: StateFlow<String> = mutableStatus.asStateFlow()

    private const val INTERVAL_MS = 1_800L
    private const val MATCH = 0.30f
    private const val SURE = 0.45f
    private const val MARGIN = 0.04f

    private val main = Handler(Looper.getMainLooper())
    private val worker: Handler by lazy { Handler(HandlerThread("on-screen-cast").apply { start() }.looper) }
    private var appContext: Context? = null
    @Volatile private var watching = false
    @Volatile private var busy = false

    private var detector: Interpreter? = null
    private var embedder: Interpreter? = null
    private var loadFailed = false

    private class Known(val person: DualScreenPerson, val vector: FloatArray)
    private var galleryKey: String? = null
    private var gallery: List<Known> = emptyList()
    /** Recent sightings: name -> how many of the last few checks found them. */
    private val recent = ArrayDeque<Set<String>>()

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    /** The Info tab is showing: look. Hidden: stop. */
    fun setWatching(on: Boolean) {
        if (watching == on) return
        watching = on
        main.removeCallbacks(tick)
        if (on && DualScreenSettings.isOn(DualScreenSettings.Feature.OnScreenCast)) {
            mutableStatus.value = "Looking for faces…"
            main.post(tick)
        } else {
            mutablePeople.value = emptyList()
            recent.clear()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!watching || !DualScreenSettings.isOn(DualScreenSettings.Feature.OnScreenCast)) return
            main.postDelayed(this, INTERVAL_MS)
            val state = DualScreenBridge.state.value ?: ThorCast.nowPlaying()?.takeIf { ThorCast.isLink() } ?: return
            if (busy || state.liveChannelKey != null) return
            val cast = state.cast.filter { !it.photoUrl.isNullOrBlank() }.take(16)
            if (cast.isEmpty()) {
                mutableStatus.value = "No cast photos for this title"
                return
            }
            busy = true
            val key = state.title + "|" + cast.joinToString(",") { it.name }
            if (key != galleryKey) {
                worker.post {
                    try {
                        learn(key, cast)
                    } finally {
                        busy = false
                    }
                }
                return
            }
            val playing = if (ThorCast.isLink()) ThorCast.tvPlaying() else state.isPlaying
            if (!playing && mutablePeople.value.isNotEmpty()) {
                busy = false
                return
            }
            val capture: (Int, (android.graphics.Bitmap?) -> Unit) -> Unit = if (ThorCast.isLink()) ThorLink::snapshot else Ambilight::captureVideo
            capture(640) { frame ->
                if (frame == null) {
                    busy = false
                    Log.w(TAG, "No video frame (protected video, or no picture yet)")
                    mutableStatus.value = "Can't read the picture"
                    return@capture
                }
                worker.post {
                    try {
                        look(frame)
                    } catch (error: Throwable) {
                        Log.w(TAG, "Look failed", error)
                    } finally {
                        frame.recycle()
                        busy = false
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ models

    private fun ensureModels(): Boolean {
        if (detector != null && embedder != null) return true
        if (loadFailed) return false
        val context = appContext ?: return false
        return try {
            fun load(name: String): ByteBuffer {
                val bytes = context.assets.open("faces/$name").use { it.readBytes() }
                return ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() }
            }
            val options = Interpreter.Options().setNumThreads(2)
            detector = Interpreter(load("face_detection_short_range.tflite"), options)
            embedder = Interpreter(load("intel0095_float32.tflite"), options)
            true
        } catch (error: Throwable) {
            Log.w(TAG, "Couldn't load face models", error)
            loadFailed = true
            mutableStatus.value = "Face models couldn't load (${error.javaClass.simpleName})"
            false
        }
    }

    // ------------------------------------------------------------------ the cast's faces

    private fun learn(key: String, cast: List<DualScreenPerson>) {
        if (!ensureModels()) return
        val learned = ArrayList<Known>()
        cast.forEachIndexed { index, person ->
            mutableStatus.value = "Learning the cast's faces (${index + 1}/${cast.size})…"
            val photo = download(person.photoUrl ?: return@forEachIndexed) ?: return@forEachIndexed
            try {
                val face = detect(photo, RectF(0f, 0f, photo.width.toFloat(), photo.height.toFloat()))
                    .maxByOrNull { it.box.width() * it.box.height() } ?: return@forEachIndexed
                embed(photo, face)?.let { learned += Known(person, it) }
            } finally {
                photo.recycle()
            }
        }
        gallery = learned
        galleryKey = key
        Log.i(TAG, "Learned ${learned.size} of ${cast.size} cast faces for '$key'")
        recent.clear()
        mutableStatus.value = if (learned.isEmpty()) "Couldn't find faces in the cast photos" else "Looking for faces…"
    }

    private fun download(url: String): Bitmap? = runCatching {
        // A bigger photo gives the face detector more to go on.
        val sized = url.replace(Regex("/t/p/w(45|92|154|185)/"), "/t/p/w300/")
        val connection = URL(sized).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        try {
            connection.inputStream.use { BitmapFactory.decodeStream(it) }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    // ------------------------------------------------------------------ the picture

    private fun look(frame: Bitmap) {
        if (!ensureModels() || gallery.isEmpty()) return
        val w = frame.width.toFloat()
        val h = frame.height.toFloat()
        // Two overlapping squares (left and right) so faces stay big enough for the detector.
        val regions = if (w > h * 1.15f) listOf(RectF(0f, 0f, h, h), RectF(w - h, 0f, w, h)) else listOf(RectF(0f, 0f, w, h))
        val faces = nms(regions.flatMap { detect(frame, it) })
            .filter { it.box.height() >= h * 0.10f }
            .sortedByDescending { it.box.width() * it.box.height() }
            .take(4)
        val seen = HashMap<String, Pair<DualScreenPerson, Float>>()
        for (face in faces) {
            val vector = embed(frame, face) ?: continue
            val scored = gallery.map { it to cosine(vector, it.vector) }.sortedByDescending { it.second }
            val best = scored.firstOrNull() ?: continue
            val second = scored.getOrNull(1)?.second ?: 0f
            if (best.second >= MATCH && best.second - second >= MARGIN) {
                val name = best.first.person.name
                if ((seen[name]?.second ?: 0f) < best.second) seen[name] = best.first.person to best.second
            }
        }
        if (faces.isNotEmpty()) {
            Log.i(TAG, "faces=${faces.size} best=" + faces.mapNotNull { f -> embed(frame, f)?.let { v -> gallery.maxOfOrNull { cosine(v, it.vector) } } }.joinToString { String.format(java.util.Locale.US, "%.2f", it) })
        }
        // Steady: someone shows after two of the last three looks (or one very sure look).
        recent.addLast(seen.keys)
        while (recent.size > 3) recent.removeFirst()
        val shown = seen.filter { (name, match) -> match.second >= SURE || recent.count { name in it } >= 2 }
        mutablePeople.value = shown.values
            .sortedByDescending { it.second }
            .map { (person, similarity) -> Person(person.name, person.role, person.photoUrl, similarity) }
        mutableStatus.value = when {
            shown.isNotEmpty() -> ""
            faces.isEmpty() -> "No faces in this shot"
            else -> "Faces in shot, but no one from the cast list"
        }
    }

    // ------------------------------------------------------------------ BlazeFace (short range)

    private class Face(val box: RectF, val points: FloatArray, val score: Float)

    /** Anchor centres for the 128×128 short-range model: 16×16×2 then 8×8×6 = 896. */
    private val anchors: FloatArray by lazy {
        val list = ArrayList<Float>()
        for ((cells, perCell) in listOf(16 to 2, 8 to 6)) {
            for (y in 0 until cells) for (x in 0 until cells) repeat(perCell) {
                list += (x + 0.5f) / cells
                list += (y + 0.5f) / cells
            }
        }
        list.toFloatArray()
    }

    private fun detect(source: Bitmap, region: RectF): List<Face> {
        val model = detector ?: return emptyList()
        val size = 128
        // Letterbox the region into the model's square.
        val side = max(region.width(), region.height())
        val scale = size / side
        val padX = (size - region.width() * scale) / 2f
        val padY = (size - region.height() * scale) / 2f
        val input = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(input).apply {
            drawColor(Color.BLACK)
            val m = Matrix().apply {
                postTranslate(-region.left, -region.top)
                postScale(scale, scale)
                postTranslate(padX, padY)
            }
            drawBitmap(source, m, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val tensor = toTensor(input, size)
        input.recycle()

        var boxesIndex = 0
        var scoresIndex = 1
        for (i in 0 until model.outputTensorCount) {
            val shape = model.getOutputTensor(i).shape()
            if (shape.last() == 16) boxesIndex = i else scoresIndex = i
        }
        val boxes = Array(1) { Array(896) { FloatArray(16) } }
        val scores = Array(1) { Array(896) { FloatArray(1) } }
        model.runForMultipleInputsOutputs(arrayOf(tensor), mapOf(boxesIndex to boxes, scoresIndex to scores))

        val found = ArrayList<Face>()
        for (i in 0 until 896) {
            val score = 1f / (1f + exp(-scores[0][i][0].coerceIn(-100f, 100f)))
            if (score < 0.6f) continue
            val raw = boxes[0][i]
            val ax = anchors[i * 2]
            val ay = anchors[i * 2 + 1]
            // Model space (0–1 of the square) -> source pixels.
            fun px(v: Float) = (v * size - padX) / scale + region.left
            fun py(v: Float) = (v * size - padY) / scale + region.top
            val cx = raw[0] / size + ax
            val cy = raw[1] / size + ay
            val bw = raw[2] / size
            val bh = raw[3] / size
            val box = RectF(px(cx - bw / 2), py(cy - bh / 2), px(cx + bw / 2), py(cy + bh / 2))
            val points = FloatArray(12) { k -> if (k % 2 == 0) px(raw[4 + k] / size + ax) else py(raw[4 + k] / size + ay) }
            found += Face(box, points, score)
        }
        return nms(found)
    }

    private fun nms(faces: List<Face>): List<Face> {
        val kept = ArrayList<Face>()
        for (face in faces.sortedByDescending { it.score }) {
            if (kept.none { iou(it.box, face.box) > 0.3f }) kept += face
        }
        return kept
    }

    private fun iou(a: RectF, b: RectF): Float {
        val ix = max(0f, min(a.right, b.right) - max(a.left, b.left))
        val iy = max(0f, min(a.bottom, b.bottom) - max(a.top, b.top))
        val inter = ix * iy
        val union = a.width() * a.height() + b.width() * b.height() - inter
        return if (union <= 0f) 0f else inter / union
    }

    // ------------------------------------------------------------------ face fingerprint

    /** ArcFace 112×112 positions of the eyes, nose tip and mouth centre. */
    private val template = floatArrayOf(38.2946f, 51.6963f, 73.5318f, 51.5014f, 56.0252f, 71.7366f, 56.1396f, 92.2848f)

    private fun embed(source: Bitmap, face: Face): FloatArray? {
        val model = embedder ?: return null
        val size = model.getInputTensor(0).shape().let { if (it.size == 4) it[1] else 128 }
        val p = face.points
        // Eyes as they sit in the picture (left one first), then nose tip and mouth.
        val (lx, ly, rx, ry) = if (p[0] <= p[2]) listOf(p[0], p[1], p[2], p[3]) else listOf(p[2], p[3], p[0], p[1])
        val src = floatArrayOf(lx, ly, rx, ry, p[4], p[5], p[6], p[7])
        val s = similarity(src, template) ?: return null
        // ArcFace template -> the 96×112 template of the re-identification model, scaled to its input.
        val kx = size / 96f
        val ky = size / 112f
        val kt = -8f * size / 96f
        val m = Matrix().apply {
            setValues(floatArrayOf(kx * s[0], kx * s[1], kx * s[2] + kt, ky * s[3], ky * s[4], ky * s[5], 0f, 0f, 1f))
        }
        val crop = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(crop).apply {
            drawColor(Color.BLACK)
            drawBitmap(source, m, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        // The re-identification model was trained on raw BGR pixels (0–255), unlike BlazeFace.
        val tensor = toTensor(crop, size, bgrRaw = true)
        crop.recycle()
        val dim = model.getOutputTensor(0).shape().last()
        val out = Array(1) { FloatArray(dim) }
        model.run(tensor, out)
        val v = out[0]
        val norm = sqrt(v.fold(0f) { acc, x -> acc + x * x })
        if (norm <= 0f) return null
        return FloatArray(v.size) { v[it] / norm }
    }

    /** Least-squares similarity (rotation, scale, shift) mapping [src] points onto [dst]: a, -b, tx, b, a, ty. */
    private fun similarity(src: FloatArray, dst: FloatArray): FloatArray? {
        val n = src.size / 2
        var msx = 0f; var msy = 0f; var mdx = 0f; var mdy = 0f
        for (i in 0 until n) { msx += src[2 * i]; msy += src[2 * i + 1]; mdx += dst[2 * i]; mdy += dst[2 * i + 1] }
        msx /= n; msy /= n; mdx /= n; mdy /= n
        var sxx = 0f; var numA = 0f; var numB = 0f
        for (i in 0 until n) {
            val x = src[2 * i] - msx
            val y = src[2 * i + 1] - msy
            val u = dst[2 * i] - mdx
            val v = dst[2 * i + 1] - mdy
            sxx += x * x + y * y
            numA += x * u + y * v
            numB += x * v - y * u
        }
        if (sxx <= 1e-6f) return null
        val a = numA / sxx
        val b = numB / sxx
        val tx = mdx - (a * msx - b * msy)
        val ty = mdy - (b * msx + a * msy)
        return floatArrayOf(a, -b, tx, b, a, ty)
    }

    /** As [1, size, size, 3]: RGB scaled to -1…1 (BlazeFace), or BGR 0–255 ([bgrRaw], the OpenVINO model). */
    private fun toTensor(bitmap: Bitmap, size: Int, bgrRaw: Boolean = false): ByteBuffer {
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        val buffer = ByteBuffer.allocateDirect(size * size * 3 * 4).order(ByteOrder.nativeOrder())
        for (pixel in pixels) {
            val r = ((pixel shr 16) and 0xFF).toFloat()
            val g = ((pixel shr 8) and 0xFF).toFloat()
            val b = (pixel and 0xFF).toFloat()
            if (bgrRaw) {
                buffer.putFloat(b); buffer.putFloat(g); buffer.putFloat(r)
            } else {
                buffer.putFloat(r / 127.5f - 1f); buffer.putFloat(g / 127.5f - 1f); buffer.putFloat(b / 127.5f - 1f)
            }
        }
        buffer.rewind()
        return buffer
    }

    private fun cosine(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        for (i in 0 until min(a.size, b.size)) dot += a[i] * b[i]
        return dot
    }
}
