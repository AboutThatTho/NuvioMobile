package com.nuvio.tv.thor.theater

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How a watch-party guest looks in the theater: Nuvio Thor's own characters (the "regulars" of the v2 design: a rounded
 * head, ears, a hair style with real volume, a shirt in their colour). Five independent choices: skin, hair style, hair
 * colour, shirt and eyes. Everyone gets a look made from their name; on this Thor you pick your own in My look.
 */
data class TheaterLook(val skin: Int, val hair: Int, val hairColor: Int, val top: Int, val eyes: Int) {
    val skinColor: Color get() = SKINS[skin.mod(SKINS.size)]
    val hairTint: Color get() = HAIR_COLORS[hairColor.mod(HAIR_COLORS.size)]
    val topColor: Color get() = TOPS[top.mod(TOPS.size)]
    val style: HairStyle get() = HairStyle.entries[hair.mod(HairStyle.entries.size)]
    val eyeStyle: EyeStyle get() = EyeStyle.entries[eyes.mod(EyeStyle.entries.size)]

    /** As it goes to the rest of the party: "skin,hair,hair colour,shirt,eyes". */
    fun encode(): String = "$skin,$hair,$hairColor,$top,$eyes"

    companion object {
        val SKINS = listOf(
            Color(0xFFFFE0B3), Color(0xFFFFC38C), Color(0xFFE8A67F), Color(0xFFD99058),
            Color(0xFFC6774E), Color(0xFFAF6141), Color(0xFF975037), Color(0xFF88452E),
        )
        val HAIR_COLORS = listOf(
            Color(0xFF171525), Color(0xFF1F1A32), Color(0xFF211828), Color(0xFF301828), Color(0xFF9E3826),
            Color(0xFFEDAD5D), Color(0xFF243B46), Color(0xFF6640AE), Color(0xFF9AA0A8), Color(0xFFE0609C),
        )
        val TOPS = listOf(
            Color(0xFF46C5AD), Color(0xFF9A81FF), Color(0xFFF05F85), Color(0xFF289ED3), Color(0xFFFF9632),
            Color(0xFF5E8CDC), Color(0xFF81D284), Color(0xFFEF6150), Color(0xFFEDEDED), Color(0xFF3A3F47),
        )
        val HAIR_NAMES = HairStyle.entries.map { it.label }

        /** Someone's look as their Thor sent it (null when it isn't one). */
        fun decode(wire: String?): TheaterLook? {
            val n = wire?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 5 } ?: return null
            return TheaterLook(n[0].mod(SKINS.size), n[1].mod(HairStyle.entries.size), n[2].mod(HAIR_COLORS.size), n[3].mod(TOPS.size), n[4].mod(EyeStyle.entries.size))
        }
        val EYE_NAMES = EyeStyle.entries.map { it.label }

        /** A look of their own for someone, made from their id and name; [profileColor] picks the shirt when given. */
        fun of(id: String, name: String, profileColor: String?): TheaterLook {
            val h = (id + "·" + name).hashCode().toLong() and 0xFFFFFFFFL
            val top = profileColor?.let(::nearestTop) ?: ((h / 7) % TOPS.size).toInt()
            return TheaterLook(
                skin = (h % SKINS.size).toInt(),
                hair = ((h / 11) % HairStyle.entries.size).toInt(),
                hairColor = ((h / 13) % 8).toInt(), // the natural ones; the last two are for picking
                top = top,
                eyes = ((h / 17) % EyeStyle.entries.size).toInt(),
            )
        }

        private fun nearestTop(hex: String): Int? {
            val value = hex.trim().removePrefix("#").toLongOrNull(16) ?: return null
            val r = (value shr 16 and 0xFF).toInt(); val g = (value shr 8 and 0xFF).toInt(); val b = (value and 0xFF).toInt()
            return TOPS.indices.minByOrNull { i ->
                val c = TOPS[i]
                val dr = c.red * 255 - r; val dg = c.green * 255 - g; val db = c.blue * 255 - b
                dr * dr + dg * dg + db * db
            }
        }
    }
}

/** The hair styles (the regulars': Sam's bun, Kenji's spikes, Maya's curls, Ron's beard, Dre's coils, Liv's ponytail, Kai's beanie, Ivy's top knot). */
enum class HairStyle(val label: String) {
    Bun("Bun"), Spiky("Spiky"), Curls("Curls"), Beard("Beard"), Coils("Coils"),
    Ponytail("Ponytail"), Beanie("Beanie"), TopKnot("Top knot"), Short("Short"),
}

enum class EyeStyle(val label: String) { Happy("Happy"), Small("Small"), Dots("Dots"), Bold("Bold"), Glasses("Glasses") }

/** This Thor's own look, and the theater's settings, kept on the device. */
object TheaterPrefs {
    private const val PREFS = "nuvio_thor_theater"
    private var context: Context? = null
    private val _mine = MutableStateFlow<TheaterLook?>(null)
    /** The look picked on this Thor (null: the one made from the name). */
    val mine: StateFlow<TheaterLook?> = _mine.asStateFlow()
    private val _lighting = MutableStateFlow(true)
    /** Lights up (true): the film's light at full strength. Down: the spill dimmed (x 0.45). */
    val lighting: StateFlow<Boolean> = _lighting.asStateFlow()
    private val _motion = MutableStateFlow(IdleMotion.Subtle)
    /** How much the audience moves on its own (Theater motion, under More). */
    val motion: StateFlow<IdleMotion> = _motion.asStateFlow()

    fun init(app: Context) {
        if (context != null) return
        context = app
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _lighting.value = p.getBoolean("lighting", true)
        _motion.value = IdleMotion.entries.firstOrNull { it.name == p.getString("motion", null) } ?: IdleMotion.Subtle
        if (p.contains("skin")) _mine.value = TheaterLook(p.getInt("skin", 0), p.getInt("hair", 0), p.getInt("hair_color", 0), p.getInt("top", 0), p.getInt("eyes", 0))
    }

    private fun edit(block: android.content.SharedPreferences.Editor.() -> Unit) {
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.apply { block(); apply() }
    }

    fun setMine(look: TheaterLook) {
        _mine.value = look
        edit { putInt("skin", look.skin).putInt("hair", look.hair).putInt("hair_color", look.hairColor).putInt("top", look.top).putInt("eyes", look.eyes) }
    }

    fun setLighting(on: Boolean) { _lighting.value = on; edit { putBoolean("lighting", on) } }

    fun cycleMotion() {
        val next = IdleMotion.entries[(_motion.value.ordinal + 1) % IdleMotion.entries.size]
        _motion.value = next
        edit { putString("motion", next.name) }
    }
}
