package com.nuvio.tv.livetv.ondemand

/** The focused row (to the [lastShown] one, when scrolled by finger) and a small forward margin, independently for Movies and Series. */
internal fun vodHomeWindow(groups: List<VodCategory>, kind: VodKind, focused: String?, count: Int, lastShown: String? = null): List<VodCategory> {
    val sameKind = groups.filter { it.kind == kind }
    val start = sameKind.indexOfFirst { it.uid == focused }.coerceAtLeast(0)
    val last = maxOf(start, sameKind.indexOfFirst { it.uid == lastShown })
    return sameKind.subList(start, (last + count).coerceAtMost(sameKind.size))
}
