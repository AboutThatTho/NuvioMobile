package com.nuvio.tv.core.util

import java.util.Collections

/**
 * A map for keeping answers in memory, safe from any thread: past [most] entries the one used longest ago goes.
 * The launcher runs for days, so a cache with no limit only ever grows.
 */
internal fun <K, V> boundedCache(most: Int): MutableMap<K, V> = Collections.synchronizedMap(
    object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > most
    }
)
