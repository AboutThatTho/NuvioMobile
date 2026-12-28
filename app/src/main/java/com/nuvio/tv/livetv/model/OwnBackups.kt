package com.nuvio.tv.livetv.model

/**
 * Your own say in which channels stand in for each other, on top of the ones found by name:
 * [added] are channels you picked as a backup, [notSame] are matches you said are wrong. Both are
 * kept by the original channel's tag and count in both directions.
 */
data class OwnBackups(
    val added: Map<String, List<String>> = emptyMap(),
    val notSame: Map<String, List<String>> = emptyMap(),
) {
    /** The channels you made a backup of [key], or [key] a backup of, in the order you added them. */
    fun addedTo(key: String): List<String> = linked(added, key)

    fun notSameAs(key: String): List<String> = linked(notSame, key)

    fun isNotSame(a: String, b: String): Boolean = ChannelPlacement.baseKeyOf(b) in notSameAs(a)

    /** [automatic] without the wrong matches, after the channels you added ([find] gives those that still exist). */
    fun apply(key: String, automatic: List<LiveChannel>, find: (String) -> LiveChannel?): List<LiveChannel> {
        if (added.isEmpty() && notSame.isEmpty()) return automatic
        val base = ChannelPlacement.baseKeyOf(key)
        val wrong = notSameAs(base).toSet()
        return (addedTo(base).mapNotNull(find) + automatic.filter { ChannelPlacement.baseKeyOf(it.key) !in wrong })
            .distinctBy { ChannelPlacement.baseKeyOf(it.key) }
            .filter { ChannelPlacement.baseKeyOf(it.key) != base }
    }

    fun withAdded(a: String, b: String): OwnBackups {
        val x = ChannelPlacement.baseKeyOf(a)
        val y = ChannelPlacement.baseKeyOf(b)
        if (x == y) return this
        return OwnBackups(if (y in addedTo(x)) added else put(added, x, y), cut(notSame, x, y))
    }

    fun withNotSame(a: String, b: String): OwnBackups {
        val x = ChannelPlacement.baseKeyOf(a)
        val y = ChannelPlacement.baseKeyOf(b)
        if (x == y) return this
        return OwnBackups(cut(added, x, y), if (y in notSameAs(x)) notSame else put(notSame, x, y))
    }

    /** Back to what the names say: neither added nor marked as wrong. */
    fun without(a: String, b: String): OwnBackups {
        val x = ChannelPlacement.baseKeyOf(a)
        val y = ChannelPlacement.baseKeyOf(b)
        return OwnBackups(cut(added, x, y), cut(notSame, x, y))
    }

    /**
     * One station's copies split so no two you marked as different stay together: each goes with
     * the first ones it isn't marked against.
     */
    fun split(copies: List<LiveChannel>): List<List<LiveChannel>> {
        if (notSame.isEmpty() || copies.none { notSameAs(it.key).isNotEmpty() }) return listOf(copies)
        val sets = ArrayList<MutableList<LiveChannel>>()
        for (copy in copies) {
            val wrong = notSameAs(copy.key).toSet()
            val home = sets.firstOrNull { set -> set.none { ChannelPlacement.baseKeyOf(it.key) in wrong } }
            if (home != null) home += copy else sets += arrayListOf(copy)
        }
        return sets
    }

    companion object {
        private fun linked(map: Map<String, List<String>>, key: String): List<String> {
            if (map.isEmpty()) return emptyList()
            val base = ChannelPlacement.baseKeyOf(key)
            return (map[base].orEmpty() + map.entries.filter { base in it.value }.map { it.key }).distinct()
        }

        private fun put(map: Map<String, List<String>>, x: String, y: String) = map + (x to (map[x].orEmpty() + y))

        private fun cut(map: Map<String, List<String>>, x: String, y: String): Map<String, List<String>> =
            map.mapValues { (k, v) -> if (k == x) v - y else if (k == y) v - x else v }.filterValues { it.isNotEmpty() }

        /** The same map with every channel tag, in front and in the lists, changed by [move] (null drops it). */
        fun mapKeys(map: Map<String, List<String>>, move: (String) -> String?): Map<String, List<String>> {
            val out = LinkedHashMap<String, List<String>>()
            map.forEach { (k, v) ->
                val key = move(k) ?: return@forEach
                val list = (out[key].orEmpty() + v.mapNotNull(move)).distinct().filter { it != key }
                if (list.isNotEmpty()) out[key] = list
            }
            return out
        }
    }
}
