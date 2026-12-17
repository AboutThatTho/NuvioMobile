package com.nuvio.tv.thor.avatar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import android.view.Choreographer
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.ToneMapper
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.SwapChainFlags
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** The 3D side: one Filament engine for the app (main thread only), the outfit files read on demand. */
internal object AvatarEngine {
    private var state = 0 // 0 not tried, 1 ready, -1 not available
    lateinit var engine: Engine
        private set
    lateinit var loader: AssetLoader
        private set
    lateinit var resources: ResourceLoader
        private set
    private lateinit var materials: UbershaderProvider
    private var appContext: Context? = null
    private val files = object : LinkedHashMap<String, ByteBuffer>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteBuffer>?) = size > 10
    }

    val available: Boolean get() = state == 1 && draws.value != false

    /** Whether 3D actually draws on this device: null until checked, then the answer (kept per app build). */
    val draws = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)

    /** Simpler drawing (no post-processing, anti-aliasing or dynamic resolution), for GPUs that draw nothing otherwise. */
    @Volatile var safeMode = false
        private set

    /** What happened while starting 3D, shown on the Nuvitar page so a problem can be reported from a photo. */
    val notes = java.util.Collections.synchronizedList(ArrayList<String>())
    fun note(text: String) { if (notes.size < 12) notes += text; Log.i("ThorAvatar3D", text) }

    private fun prefs() = appContext?.getSharedPreferences("thor_avatar3d", Context.MODE_PRIVATE)
    private val buildTag: String get() = com.nuvio.tv.BuildConfig.VERSION_NAME

    private val checking = Mutex()

    /**
     * Draws one Nuvitar off screen and checks that something came out. If nothing does, tries again in safe mode;
     * if that fails too, 3D is turned off here and the 2D Nuvitar is used instead. Remembered for this app build.
     */
    suspend fun check(context: Context): Boolean = withContext(Dispatchers.Main) {
        checking.withLock {
            draws.value?.let { return@withLock it }
            if (!ensure(context)) { draws.value = false; return@withLock false }
            val saved = prefs()?.getString("verdict", null)?.split('|')
            if (saved != null && saved.size == 3 && saved[0] == buildTag) {
                safeMode = saved[1] == "safe"
                note("3D: ${saved[2]} (checked before)")
                draws.value = saved[2] == "draws"
                return@withLock draws.value == true
            }
            note("3D: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · ${android.os.Build.SUPPORTED_ABIS.firstOrNull()} · ${runCatching { engine.backend.name }.getOrDefault("?")} · level ${runCatching { engine.activeFeatureLevel.name }.getOrDefault("?")}")
            var ok = false
            for (safe in listOf(false, true)) {
                safeMode = safe
                val px = runCatching { testDraw() }.onFailure { note("3D test failed: ${it.javaClass.simpleName} ${it.message.orEmpty()}") }.getOrDefault(-1)
                note("3D ${if (safe) "safe mode" else "normal"}: " + when { px < 0 -> "no picture came back"; px == 0 -> "drew nothing"; else -> "drew $px pixels" })
                if (px > 40) { ok = true; break }
            }
            if (!ok) safeMode = false
            prefs()?.edit()?.putString("verdict", "$buildTag|${if (safeMode) "safe" else "normal"}|${if (ok) "draws" else "blank"}")?.apply()
            draws.value = ok
            ok
        }
    }

    /** Forget the answer and test again (from the Nuvitar page). */
    fun recheck() {
        prefs()?.edit()?.remove("verdict")?.apply()
        notes.clear()
        draws.value = null
        AvatarPortraits.reset()
    }

    /** Pixels with some colour in one off-screen picture of a starting-point Nuvitar, or -1 if none came back. */
    private suspend fun testDraw(): Int {
        val stage = AvatarStage.offscreen(96, 160)
        try {
            stage.framing = Framing.Full
            stage.show(listOf(Avatar3DLook.startingPoints().first()))
            delay(1)
            val bmp = stage.capture() ?: return -1
            var count = 0
            val pixels = IntArray(bmp.width * bmp.height)
            bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            for (p in pixels) if ((p ushr 24) > 16) count++
            bmp.recycle()
            return count
        } finally {
            stage.destroy()
        }
    }

    fun ensure(context: Context): Boolean {
        if (state != 0) return state == 1
        state = runCatching {
            appContext = context.applicationContext
            AvatarCatalog.load(context)
            if (AvatarCatalog.outfits.isEmpty()) error("no outfits")
            Gltfio.init()
            engine = Engine.create()
            materials = UbershaderProvider(engine)
            loader = AssetLoader(engine, materials, EntityManager.get())
            resources = ResourceLoader(engine)
            1
        }.getOrElse {
            Log.w("ThorAvatar3D", "3D isn't available on this device", it)
            -1
        }
        return state == 1
    }

    fun file(outfit: String): ByteBuffer? {
        val cached = files[outfit] ?: run {
            val bytes = runCatching { appContext!!.assets.open("thor_avatar/$outfit.glb").use { it.readBytes() } }.getOrNull() ?: return null
            ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.flip(); files[outfit] = it }
        }
        return cached.duplicate().also { it.rewind() }
    }
}

enum class Framing { Full, Head, Bust, Feet }

/**
 * A 3D stage with one or more avatars side by side (a party line-up), in soft studio light, each playing an
 * animation in step across its four pieces. Draws into a TextureView, or off screen for still pictures.
 */
class AvatarStage private constructor(
    private val textureView: TextureView?,
    offscreenWidth: Int,
    offscreenHeight: Int,
) : Choreographer.FrameCallback {
    constructor(textureView: TextureView) : this(textureView, 0, 0)

    private val engine = AvatarEngine.engine
    private val renderer: Renderer = engine.createRenderer()
    private val scene: Scene = engine.createScene()
    private val view: View = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(cameraEntity)
    private val sun = EntityManager.get().create()
    private val fill = EntityManager.get().create()
    private val rim = EntityManager.get().create()
    private val ibl: IndirectLight
    private val grading: ColorGrading
    private var swapChain: SwapChain? = null
    private val choreographer = Choreographer.getInstance()
    private var running = false
    private var destroyed = false
    private val startNanos = System.nanoTime()
    private var width = offscreenWidth.coerceAtLeast(1)
    private var height = offscreenHeight.coerceAtLeast(1)

    var framing = Framing.Full
        set(value) { field = value; frameCamera() }
    var yaw = 0f
    /** Which avatar steps forward (-1: nobody). */
    var featured = -1
        set(value) { field = value; rigs.forEachIndexed { i, r -> r.targetForward = if (i == value) 0.5f else 0f } }

    /** One outfit piece, and the bones Nuvitar proportions change (entity, rest pose, scale x/y/z). */
    private class Piece(val asset: FilamentAsset, val slot: String) {
        val bones = ArrayList<Triple<Int, FloatArray, FloatArray>>()
    }

    private inner class Rig(var look: Avatar3DLook) {
        var x = 0f
        val pieces = ArrayList<Piece>()
        var animation = "Idle_Neutral"
        var animationStart = 0f
        var once: String? = null
        var forward = 0f
        var targetForward = 0f

        fun build() {
            val rm = engine.renderableManager
            listOf("head", "body", "legs", "feet").forEach { slot ->
                val outfitId = look.slot(slot)
                val outfit = AvatarCatalog.outfits[outfitId] ?: return@forEach
                val part = outfit.parts[slot] ?: return@forEach
                val keep = part.node
                val extra = setOfNotNull(part.face.takeIf { slot == "head" }, part.shadow.takeIf { slot == "body" })
                val buffer = AvatarEngine.file(outfitId) ?: return@forEach AvatarEngine.note("3D: couldn't read $outfitId")
                val asset = AvatarEngine.loader.createAsset(buffer) ?: return@forEach AvatarEngine.note("3D: couldn't load $outfitId")
                AvatarEngine.resources.loadResources(asset)
                asset.releaseSourceData()
                asset.entities.forEach { e ->
                    if (!rm.hasComponent(e)) {
                        scene.addEntity(e)
                    } else if (asset.getName(e) == keep || asset.getName(e) in extra) {
                        // Skinned: the pose moves it beyond its bind-pose bounds.
                        rm.setCulling(rm.getInstance(e), false)
                        scene.addEntity(e)
                    }
                }
                val piece = Piece(asset, slot)
                val tm = engine.transformManager
                fun bone(name: String, scale: FloatArray) {
                    val e = asset.getFirstEntityByName(name)
                    if (e == 0 || !tm.hasComponent(e)) return
                    piece.bones += Triple(e, tm.getTransform(tm.getInstance(e), FloatArray(16)), scale)
                }
                val h = NuvitarStyle.HEAD_SCALE
                bone("Head", floatArrayOf(h, h, h))
                NuvitarStyle.LEG_BONES.forEach { bone(it, floatArrayOf(1f, NuvitarStyle.LEG_SCALE, 1f)) }
                pieces += piece
            }
            colour()
        }

        fun colour() {
            pieces.forEach { piece ->
                piece.asset.instance.materialInstances.forEach { mi ->
                    val name = mi.name ?: return@forEach
                    if (name in AvatarColors.FACE_MATERIALS && name != "Iris") return@forEach
                    val hex = when {
                        name == "Iris" -> look.eyes
                        name == "Skin" -> look.skin
                        name == "Skin_Darker" -> shade(look.skin, 0.86f)
                        name in AvatarColors.HAIR_MATERIALS -> look.hair
                        name == "Eye" -> look.eyes
                        name == "Eyebrows" -> look.brows
                        else -> look.colors["${piece.slot}:$name"]
                    } ?: return@forEach
                    val c = runCatching { android.graphics.Color.parseColor(hex) }.getOrNull() ?: return@forEach
                    runCatching {
                        mi.setParameter(
                            "baseColorFactor", Colors.RgbaType.SRGB,
                            android.graphics.Color.red(c) / 255f, android.graphics.Color.green(c) / 255f, android.graphics.Color.blue(c) / 255f, 1f,
                        )
                    }
                }
            }
        }

        fun clear() {
            pieces.forEach { p ->
                scene.removeEntities(p.asset.entities)
                AvatarEngine.loader.destroyAsset(p.asset)
            }
            pieces.clear()
        }

        fun play(name: String, now: Float, oneShot: Boolean) {
            if (oneShot) once = name else { animation = name; once = null }
            animationStart = now
        }

        fun frame(now: Float, yaw: Float) {
            forward += (targetForward - forward) * 0.12f
            val tm = engine.transformManager
            val c = cos(yaw)
            val s = sin(yaw)
            val m = floatArrayOf(c, 0f, -s, 0f, 0f, 1f, 0f, 0f, s, 0f, c, 0f, x, 0f, forward, 1f)
            pieces.forEach { p ->
                tm.setTransform(tm.getInstance(p.asset.root), m)
                p.bones.forEach { (e, rest, _) -> tm.setTransform(tm.getInstance(e), rest) }
                val animator = p.asset.instance.animator
                val count = animator.animationCount
                fun find(n: String) = (0 until count).firstOrNull { animator.getAnimationName(it) == n } ?: -1
                var index = find(once ?: animation)
                if (index < 0) { once = null; index = find(animation) }
                if (index < 0) index = find("Idle")
                if (index >= 0) {
                    val duration = animator.getAnimationDuration(index).coerceAtLeast(0.01f)
                    var t = now - animationStart
                    if (once != null && t >= duration) {
                        once = null
                        animationStart = now
                        index = find(animation).coerceAtLeast(0)
                        t = 0f
                    }
                    animator.applyAnimation(index, if (once != null) t else t % animator.getAnimationDuration(index).coerceAtLeast(0.01f))
                }
                // Nuvitar proportions: scale the bones after the pose (column-major: column i times scale i).
                p.bones.forEach { (e, _, scale) ->
                    val inst = tm.getInstance(e)
                    val t = tm.getTransform(inst, FloatArray(16))
                    for (c in 0..2) for (r in 0..2) t[c * 4 + r] *= scale[c]
                    tm.setTransform(inst, t)
                }
                animator.updateBoneMatrices()
            }
        }
    }

    private val rigs = ArrayList<Rig>()
    private var spacing = 1f

    private val uiHelper: UiHelper? = textureView?.let { tv ->
        UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
            isOpaque = false
            renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: android.view.Surface) {
                    swapChain?.let { engine.destroySwapChain(it) }
                    swapChain = engine.createSwapChain(surface, swapChainFlags)
                }

                override fun onDetachedFromSurface() {
                    swapChain?.let {
                        engine.destroySwapChain(it)
                        engine.flushAndWait()
                        swapChain = null
                    }
                }

                override fun onResized(w: Int, h: Int) {
                    width = w.coerceAtLeast(1)
                    height = h.coerceAtLeast(1)
                    view.viewport = Viewport(0, 0, width, height)
                    layout()
                }
            }
            attachTo(tv)
        }
    }

    init {
        if (AvatarEngine.safeMode) {
            view.isPostProcessingEnabled = false
            view.antiAliasing = View.AntiAliasing.NONE
            view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = false }
            view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply { enabled = false }
            view.setShadowingEnabled(false)
        }
        view.scene = scene
        view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        grading = ColorGrading.Builder().toneMapper(ToneMapper.PBRNeutralToneMapper()).build(engine)
        view.colorGrading = grading
        renderer.clearOptions = Renderer.ClearOptions().apply { clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0); clear = true }
        ibl = IndirectLight.Builder().irradiance(1, floatArrayOf(0.9f, 0.9f, 0.95f)).intensity(30_000f).build(engine)
        scene.indirectLight = ibl
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            // Warm key from above left, like the studio's spotlight.
            .color(1f, 0.89f, 0.74f).intensity(90_000f).direction(-0.35f, -0.9f, -0.75f).castShadows(false)
            .build(engine, sun)
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            // A soft, neutral fill so the shadow side keeps its detail.
            .color(0.86f, 0.88f, 0.95f).intensity(20_000f).direction(0.7f, -0.25f, -0.6f).castShadows(false)
            .build(engine, fill)
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            // Cool rim from behind, picking the silhouette out of the dark backdrop.
            .color(0.62f, 0.78f, 1f).intensity(60_000f).direction(0.25f, -0.25f, 1f).castShadows(false)
            .build(engine, rim)
        scene.addEntity(sun)
        scene.addEntity(fill)
        scene.addEntity(rim)
        if (textureView == null) {
            swapChain = engine.createSwapChain(width, height, SwapChainFlags.CONFIG_TRANSPARENT or SwapChainFlags.CONFIG_READABLE)
            view.viewport = Viewport(0, 0, width, height)
        }
    }

    private fun now(): Float = (System.nanoTime() - startNanos) / 1_000_000_000f

    /** Shows [looks] side by side (avatars that didn't change are kept as they are). */
    fun show(looks: List<Avatar3DLook>) {
        if (destroyed) return
        while (rigs.size > looks.size) rigs.removeAt(rigs.lastIndex).clear()
        looks.forEachIndexed { i, look ->
            val rig = rigs.getOrNull(i)
            if (rig == null) {
                rigs += Rig(look).also { it.build() }
            } else if (rig.look != look) {
                val shapeChanged = listOf("head", "body", "legs", "feet").any { rig.look.slot(it) != look.slot(it) }
                rig.look = look
                if (shapeChanged) { rig.clear(); rig.build() } else rig.colour()
            }
        }
        featured = featured
        layout()
    }

    /** Plays [animation] on avatar [index] (-1: everyone), once then back to idle, or as the new idle. */
    fun play(animation: String, index: Int = -1, once: Boolean = true) {
        val t = now()
        rigs.forEachIndexed { i, r -> if (index < 0 || i == index) r.play(animation, t, once) }
    }

    /** Avatars stand in equal columns across the view, so names drawn under each column line up. */
    private fun layout() {
        val n = rigs.size.coerceAtLeast(1)
        val aspect = width.toFloat() / height
        val viewHeight = 2.3f
        spacing = (viewHeight * aspect / n).coerceAtLeast(0.95f)
        val start = -(n - 1) * spacing / 2f
        rigs.forEachIndexed { i, r -> r.x = start + i * spacing }
        frameCamera()
    }

    private fun frameCamera() {
        val n = rigs.size.coerceAtLeast(1)
        val aspect = width.toDouble() / height
        val fov = 26.0
        camera.setProjection(fov, aspect, 0.05, 60.0, Camera.Fov.VERTICAL)
        val t = tan(Math.toRadians(fov / 2))
        when (framing) {
            Framing.Head -> camera.lookAt(0.0, 1.8, 0.95 / t / 2 + 0.3, 0.0, 1.78, 0.0, 0.0, 1.0, 0.0)
            Framing.Bust -> camera.lookAt(0.0, 1.6, 1.45 / t / 2 + 0.3, 0.0, 1.58, 0.0, 0.0, 1.0, 0.0)
            // Shoes: the lower legs and feet, from a little above.
            Framing.Feet -> camera.lookAt(0.0, 0.62, 1.25 / t / 2 + 0.3, 0.0, 0.32, 0.0, 0.0, 1.0, 0.0)
            Framing.Full -> {
                // Nuvitars are about 2.05 tall with the big head, feet at 0.
                val h = 2.3
                val w = n * spacing + 0.1
                val dist = maxOf((h / 2) / t, (w / 2) / (t * aspect)) + 0.3
                camera.lookAt(0.0, 1.08, dist, 0.0, 1.04, 0.0, 0.0, 1.0, 0.0)
            }
        }
    }

    fun start() {
        if (running || destroyed || textureView == null) return
        running = true
        choreographer.postFrameCallback(this)
    }

    fun stop() {
        running = false
        choreographer.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running || destroyed) return
        choreographer.postFrameCallback(this)
        val t = now()
        rigs.forEach { it.frame(t, yaw) }
        val chain = swapChain ?: return
        if (uiHelper?.isReadyToRender == false) return
        if (renderer.beginFrame(chain, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    /** Off screen only: draws one frame (posed at [poseTime] of the idle) and hands back the picture. */
    suspend fun capture(poseTime: Float = 0.4f): Bitmap? {
        val chain = swapChain ?: return null
        rigs.forEach { r -> r.animationStart = now() - poseTime; r.frame(now(), yaw) }
        val buffer = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
        return withTimeoutOrNull(3_000) {
            suspendCancellableCoroutine { cont ->
                val done = Runnable {
                    if (!cont.isActive) return@Runnable
                    buffer.rewind()
                    val raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    raw.copyPixelsFromBuffer(buffer)
                    // GL rows come bottom-up.
                    val flipped = Bitmap.createBitmap(raw, 0, 0, width, height, Matrix().apply { preScale(1f, -1f) }, false)
                    raw.recycle()
                    cont.resume(flipped)
                }
                var tries = 0
                fun attempt() {
                    if (!cont.isActive) return
                    if (renderer.beginFrame(chain, 0L)) {
                        renderer.render(view)
                        renderer.readPixels(
                            0, 0, width, height,
                            Texture.PixelBufferDescriptor(buffer, Texture.Format.RGBA, Texture.Type.UBYTE, 1, 0, 0, width, Handler(Looper.getMainLooper()), done),
                        )
                        renderer.endFrame()
                        engine.flush()
                    } else if (tries++ < 10) {
                        Handler(Looper.getMainLooper()).postDelayed({ attempt() }, 16)
                    } else {
                        cont.resume(null)
                    }
                }
                attempt()
            }
        }
    }

    /** What's on screen now. */
    fun snapshot(): Bitmap? = runCatching { textureView?.bitmap }.getOrNull()

    fun destroy() {
        if (destroyed) return
        stop()
        destroyed = true
        rigs.forEach { it.clear() }
        rigs.clear()
        uiHelper?.detach()
        swapChain?.let { engine.destroySwapChain(it) }
        swapChain = null
        listOf(sun, fill, rim).forEach { engine.destroyEntity(it); EntityManager.get().destroy(it) }
        engine.destroyIndirectLight(ibl)
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyColorGrading(grading)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
    }

    companion object {
        fun offscreen(width: Int, height: Int) = AvatarStage(null, width, height)

        fun shade(hex: String, f: Float): String {
            val c = runCatching { android.graphics.Color.parseColor(hex) }.getOrDefault(0)
            return "#%02x%02x%02x".format(
                (android.graphics.Color.red(c) * f).toInt().coerceIn(0, 255),
                (android.graphics.Color.green(c) * f).toInt().coerceIn(0, 255),
                (android.graphics.Color.blue(c) * f).toInt().coerceIn(0, 255),
            )
        }
    }
}

/** Still pictures of avatars (head shots for chat and toasts, little full-body tiles for the studio), cached. */
object AvatarPortraits {
    private val lock = Mutex()
    private val cache = LruCache<String, Bitmap>(48)
    private var stage: AvatarStage? = null
    private var stageSize = 0 to 0

    /** Drop the pictures and the drawing stage (after a 3D re-test changes how pictures are drawn). */
    fun reset() {
        cache.evictAll()
        stage?.destroy()
        stage = null
        stageSize = 0 to 0
    }

    suspend fun get(context: Context, look: Avatar3DLook, framing: Framing = Framing.Head, size: Int = 192): Bitmap? {
        val w = if (framing == Framing.Full) size * 3 / 5 else size
        val h = size
        val key = "${look.toJson()}|$framing|$w"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.Main) {
            lock.withLock {
                cache.get(key)?.let { return@withLock it }
                if (!AvatarEngine.ensure(context) || AvatarEngine.draws.value == false) return@withLock null
                if (stage == null || stageSize != (w to h)) {
                    stage?.destroy()
                    stage = AvatarStage.offscreen(w, h)
                    stageSize = w to h
                }
                val s = stage!!
                s.framing = framing
                s.yaw = if (framing == Framing.Full) 0.35f else 0.18f
                s.show(listOf(look))
                delay(1)
                s.capture()?.also { cache.put(key, it) }
            }
        }
    }
}

/** Whether 3D Nuvitars draw here: null while that's being checked (once per app build), then the answer. */
@Composable
fun rememberNuvitar3D(): Boolean? {
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { AvatarEngine.check(context) }
    return AvatarEngine.draws.collectAsState().value
}

/** A still picture of an avatar. */
@Composable
fun AvatarPicture(look: Avatar3DLook, modifier: Modifier = Modifier, framing: Framing = Framing.Head, size: Int = 192) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, look, framing, size) {
        value = AvatarPortraits.get(context, look, framing, size)?.asImageBitmap()
    }
    image?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier) }
}

/** Avatars in 3D, moving. [onStage] gets the stage (for animations and snapshots). Shows nothing without 3D. */
@Composable
fun Avatar3DView(
    looks: List<Avatar3DLook>,
    modifier: Modifier = Modifier,
    yaw: Float = 0f,
    featured: Int = -1,
    framing: Framing = Framing.Full,
    onStage: (AvatarStage) -> Unit = {},
) {
    val holder = remember { arrayOfNulls<AvatarStage>(1) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).also { tv ->
                tv.isOpaque = false
                if (AvatarEngine.ensure(context) && AvatarEngine.draws.value != false) {
                    val stage = AvatarStage(tv)
                    holder[0] = stage
                    stage.framing = framing
                    stage.show(looks)
                    stage.yaw = yaw
                    stage.featured = featured
                    stage.start()
                    onStage(stage)
                }
            }
        },
        update = {
            holder[0]?.let { stage ->
                if (stage.framing != framing) stage.framing = framing
                stage.show(looks)
                stage.yaw = yaw
                if (stage.featured != featured) stage.featured = featured
            }
        },
        onRelease = { holder[0]?.destroy(); holder[0] = null },
    )
}
