package com.nuvio.tv.quest

/** How the headset is keeping up, as `report` in cpp/vr/xr.cpp tells it once a second: for the Headset test page. */
class QuestCheck(text: String) {
    private val parts = text.split('|', limit = 18)
    private fun int(i: Int) = parts.getOrNull(i)?.toIntOrNull() ?: 0
    private fun time(i: Int) = parts.getOrNull(i)?.toFloatOrNull()?.takeIf { it > 0f }

    val headset = parts[0]
    val width = int(1)
    val height = int(2)
    /** Room detail: 0 reduced, 1 normal, 2 high. */
    val detail = int(3)
    /** How sharp the picture is, in percent of what the headset asks for. */
    val sharp = int(4)
    /** Frames since the viewer came to this place, and how many of them were late. */
    val frames = int(5)
    val late = int(6)
    /** How often the headset lost its place, for how many seconds altogether, and how many seconds it only guessed it. */
    val placeLost = int(7)
    val placeSeconds = int(8)
    val guessedSeconds = int(9)
    /** The same for which way it looks. */
    val turnLost = int(10)
    val turnSeconds = int(11)
    val failed = int(12)
    /** Milliseconds for the graphics chip and the processor to make a frame; null when the headset doesn't say. */
    val drawing = time(13)
    val thinking = time(14)
    /** The original Quest, the only one that can use steady quality. */
    val first = int(16) == 1
    val problem = parts.getOrNull(17).orEmpty()

    val lateShare get() = if (frames == 0) 0f else late * 100f / frames
    val verdict get() = verdict(frames, lateShare)

    enum class Verdict { COUNTING, SMOOTH, UNEVEN, HEAVY, FROZE }

    companion object {
        /** In a word; [late] in percent. */
        fun verdict(frames: Int, late: Float) = when {
            frames < 300 -> Verdict.COUNTING
            late < 0.5f -> Verdict.SMOOTH
            late < 5f -> Verdict.UNEVEN
            else -> Verdict.HEAVY
        }
    }
}
