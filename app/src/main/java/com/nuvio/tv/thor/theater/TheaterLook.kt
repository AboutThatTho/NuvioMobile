package com.nuvio.tv.thor.theater

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How a watch-party guest looks in the theater: Nuvio Thor's own little characters (round head, simple face, a hair
 * style, a top in their profile colour). Everyone gets a look made from their name; on this Thor you pick your own.
 */
data class TheaterLook(val skin: Int, val hair: Int, val hairColor: Int, val top: Int, val eyes: Int) {
    val skinColor: Color get() = SKINS[skin.mod(SKINS.size)]
    val hairTint: Color get() = HAIR_COLORS[hairColor.mod(HAIR_COLORS.size)]
    val topColor: Color get() = TOPS[top.mod(TOPS.size)]

    companion object {
        val SKINS = listOf(Color(0xFFFFE0C4), Color(0xFFF5C9A0), Color(0xFFE0A877), Color(0xFFC0855A), Color(0xFF8D5A3B), Color(0xFF5E3A26))
        val HAIR_COLORS = listOf(Color(0xFF1C1714), Color(0xFF4A2F1E), Color(0xFF8A5A33), Color(0xFFD9B26A), Color(0xFFB8452E), Color(0xFF9AA0A8), Color(0xFF3E5BD8), Color(0xFFE0609C))
        val TOPS = listOf(Color(0xFFE5484D), Color(0xFFF76B15), Color(0xFFFFC53D), Color(0xFF46A758), Color(0xFF12A594), Color(0xFF0090FF), Color(0xFF6E56CF), Color(0xFFD6409F), Color(0xFFEDEDED), Color(0xFF3A3F47))
        /** Short, Spiky, Long, Bun, Curly, Beanie. */
        val HAIR_NAMES = listOf("Short", "Spiky", "Long", "Bun", "Curly", "Beanie")
        val EYE_NAMES = listOf("Dots", "Happy", "Wide", "Sleepy")

        /** A look of their own for someone, made from their id and name; [profileColor] picks the top when given. */
        fun of(id: String, name: String, profileColor: String?): TheaterLook {
            val h = (id + "·" + name).hashCode().toLong() and 0xFFFFFFFFL
            val top = profileColor?.let(::nearestTop) ?: ((h / 7) % TOPS.size).toInt()
            return TheaterLook(
                skin = (h % SKINS.size).toInt(),
                hair = ((h / 11) % HAIR_NAMES.size).toInt(),
                hairColor = ((h / 13) % HAIR_COLORS.size).toInt(),
                top = top,
                eyes = ((h / 17) % EYE_NAMES.size).toInt(),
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

/** This Thor's own look and seat, and the theater's settings, kept on the device. */
object TheaterPrefs {
    private const val PREFS = "nuvio_thor_theater"
    private var context: Context? = null
    private val _mine = MutableStateFlow<TheaterLook?>(null)
    /** The look picked on this Thor (null: the one made from the name). */
    val mine: StateFlow<TheaterLook?> = _mine.asStateFlow()
    private val _front = MutableStateFlow(false)
    /** Seen from the screen, looking at the audience (else from behind them). */
    val front: StateFlow<Boolean> = _front.asStateFlow()
    private val _lighting = MutableStateFlow(true)
    /** The film lights the room and the characters (off: plain house lights). */
    val lighting: StateFlow<Boolean> = _lighting.asStateFlow()
    private val _seat = MutableStateFlow(-1)
    /** The seat picked here (-1: the first free one). */
    val seat: StateFlow<Int> = _seat.asStateFlow()

    fun init(app: Context) {
        if (context != null) return
        context = app
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _front.value = p.getBoolean("front", false)
        _lighting.value = p.getBoolean("lighting", true)
        _seat.value = p.getInt("seat2", -1)
        if (p.contains("skin")) _mine.value = TheaterLook(p.getInt("skin", 0), p.getInt("hair", 0), p.getInt("hair_color", 0), p.getInt("top", 0), p.getInt("eyes", 0))
    }

    private fun edit(block: android.content.SharedPreferences.Editor.() -> Unit) {
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.apply { block(); apply() }
    }

    fun setMine(look: TheaterLook) {
        _mine.value = look
        edit { putInt("skin", look.skin).putInt("hair", look.hair).putInt("hair_color", look.hairColor).putInt("top", look.top).putInt("eyes", look.eyes) }
    }

    fun setFront(on: Boolean) { _front.value = on; edit { putBoolean("front", on) } }
    fun setLighting(on: Boolean) { _lighting.value = on; edit { putBoolean("lighting", on) } }
    fun setSeat(index: Int) { _seat.value = index; edit { putInt("seat2", index) } }
}
