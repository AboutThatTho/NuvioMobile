package com.nuvio.tv.quest

/**
 * Pulling the time bar of a film. The pull belongs to the film it began in ([QuestVr.Film.id]): if another one is open when
 * it is let go, even one that runs exactly as long, nothing happens.
 */
class QuestWind {
    private var id: String? = null

    /** Where the bar is pulled to, 0 to 1; below 0: nobody pulls it. */
    var to = -1f
        private set

    fun pull(film: QuestVr.Film, f: Float) {
        if (to < 0) id = film.id
        to = f.coerceIn(0f, 1f)
    }

    fun cancel() { to = -1f; id = null }

    /** The pull's film isn't the one that is open any more; then the pull is over. */
    fun lost(film: QuestVr.Film?): Boolean {
        if (to < 0 || film?.id == id) return false
        cancel()
        return true
    }

    /** Let go: where the film goes, in milliseconds, at least five seconds before its end; null: nowhere. */
    fun release(film: QuestVr.Film?): Long? {
        val at = to
        val same = film != null && film.id == id
        cancel()
        return if (at < 0 || !same) null else (at.toDouble() * film!!.long).toLong().coerceIn(0, (film.long - 5_000).coerceAtLeast(0))
    }
}
