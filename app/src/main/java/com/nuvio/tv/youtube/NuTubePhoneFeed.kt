package com.nuvio.tv.youtube

/** One thing in nuTube's page on an upright phone, from top to bottom (drawn by mobile/MobileNuTubeFeed.kt). */
internal sealed interface PhoneEntry {
    val key: String

    data class Heading(override val key: String, val title: String) : PhoneEntry
    /** A video or playlist; [small]: its picture beside its name. [from]: the list it plays on through. */
    data class Video(override val key: String, val item: YtItem, val from: List<YtItem>, val small: Boolean = false) : PhoneEntry
    /** A Short in a page of Shorts, two across. */
    data class Short(override val key: String, val item: YtItem, val from: List<YtItem>) : PhoneEntry
    data class Shorts(override val key: String, val items: List<YtItem>) : PhoneEntry
    /** A search's channel, on a line of its own. */
    data class Channel(override val key: String, val item: YtItem) : PhoneEntry
    /** Channels as round pictures in a row. */
    data class Channels(override val key: String, val items: List<YtItem>) : PhoneEntry
    /** Shows [count] more of [section], whose row in the page is [row] (null: all of it has been loaded). */
    data class More(override val key: String, val section: String, val count: Int, val row: Int?) : PhoneEntry
}

/** [endless]: the row of the page whose next videos load as the end comes near. */
internal class PhoneFeed(val entries: List<PhoneEntry>, val endless: Int? = null)

/** How many videos a section shows at first, and how many more each time. */
internal const val PHONE_SECTION = 4

/** Where the Shorts come in a feed: after this many videos (an even number, for a tablet's two across). */
private const val SHORTS_AFTER = 2

/** The most channels over a search's videos; the Channels filter has them all. */
private const val SEARCH_CHANNELS = 2

/**
 * The page as a phone lists it, as the YouTube app does: one video under the other. Home and a search are one long
 * list; the other pages of rows have a heading and the first few videos of each row. [shown]: how many videos a
 * section has been opened to; [shortsTitle] and the others are headings the page has no words for.
 */
internal fun phoneFeed(page: YtUiState, shown: Map<String, Int>, shortsTitle: String, relevantTitle: String, latestTitle: String): PhoneFeed = when {
    page.rows.isEmpty() -> phoneGrid(page, shown, shortsTitle, relevantTitle, latestTitle)
    page.search != null || (page.tab == YtTab.HOME && page.subTitle == null) -> oneList(page, shortsTitle)
    else -> sections(page, shown)
}

private fun List<YtItem>.all(kind: YtKind) = isNotEmpty() && all { it.kind == kind }
private fun List<YtItem>.allShorts() = isNotEmpty() && all { it.isShorts }

/** The first row's videos (Recommended, on Home), then the next row's once that one has no more. */
private fun oneList(page: YtUiState, shortsTitle: String): PhoneFeed {
    val shorts = page.rows.filter { it.items.allShorts() }.flatMap { it.items }.toMutableList()
    val cards = mutableListOf<PhoneEntry>()
    val seen = HashSet<String>()
    var endless: Int? = null
    for ((i, row) in page.rows.withIndex()) {
        if (row.items.allShorts() || row.items.all(YtKind.CHANNEL)) continue
        row.items.forEach { item ->
            if (item.isShorts) shorts += item
            else if (seen.add(item.uniqueKey())) {
                cards += if (item.kind == YtKind.CHANNEL) PhoneEntry.Channel(item.uniqueKey(), item) else PhoneEntry.Video(item.uniqueKey(), item, row.items)
            }
        }
        if (row.canLoadMore) { endless = i; break }
    }
    val channels = page.rows.filter { page.search != null && it.items.all(YtKind.CHANNEL) }.flatMap { it.items }
        .distinctBy { it.uniqueKey() }.filter { seen.add(it.uniqueKey()) }.take(SEARCH_CHANNELS)
    return PhoneFeed(buildList {
        channels.forEach { add(PhoneEntry.Channel(it.uniqueKey(), it)) }
        addAll(cards.take(SHORTS_AFTER))
        if (shorts.isNotEmpty()) {
            add(PhoneEntry.Heading("shorts title", shortsTitle)) // theme-check: ok: a list key
            add(PhoneEntry.Shorts("shorts", shorts.distinctBy { it.uniqueKey() }))
        }
        addAll(cards.drop(SHORTS_AFTER))
    }, endless)
}

/** Each row under its heading: Shorts and channels in a row, videos under each other, the rest behind Show More. */
private fun sections(page: YtUiState, shown: Map<String, Int>): PhoneFeed {
    val keys = rowKeys(page.rows)
    val onlyOne = page.rows.singleOrNull()?.items?.let { !it.allShorts() && !it.all(YtKind.CHANNEL) } == true
    return PhoneFeed(buildList {
        page.rows.forEachIndexed { i, row ->
            val key = keys[i]
            if (row.title.isNotBlank()) add(PhoneEntry.Heading("$key title", row.title))
            when {
                row.items.allShorts() -> add(PhoneEntry.Shorts("$key shorts", row.items))
                row.items.all(YtKind.CHANNEL) -> add(PhoneEntry.Channels("$key channels", row.items))
                else -> section(key, row.items, if (onlyOne) row.items.size else shown[key] ?: PHONE_SECTION, i.takeIf { row.canLoadMore && !onlyOne })
            }
        }
    }, if (onlyOne && page.rows.single().canLoadMore) 0 else null)
}

private fun MutableList<PhoneEntry>.section(key: String, items: List<YtItem>, limit: Int, row: Int?) {
    items.take(limit).forEach { add(PhoneEntry.Video("$key ${it.uniqueKey()}", it, items)) }
    val left = items.size - limit
    if (left > 0 || row != null) add(PhoneEntry.More("$key more", key, if (row != null) PHONE_SECTION else minOf(PHONE_SECTION, left), row))
}

/** A page that is one long list: Subscriptions (with its channels, Most Relevant and Shorts over it), History, a playlist. */
private fun phoneGrid(page: YtUiState, shown: Map<String, Int>, shortsTitle: String, relevantTitle: String, latestTitle: String): PhoneFeed {
    val small = page.isPlaylist || (page.subTitle == null && (page.tab == YtTab.HISTORY || page.tab == YtTab.PLAYLISTS))
    return PhoneFeed(buildList {
        page.subs?.let { subs ->
            val channels = (subs.topChannels + subs.channels).distinctBy { it.uniqueKey() }
            if (channels.isNotEmpty()) add(PhoneEntry.Channels("channels", channels))
            if (subs.relevant.isNotEmpty()) {
                add(PhoneEntry.Heading("relevant title", subs.relevantTitle ?: relevantTitle)) // theme-check: ok: a list key
                section("relevant", subs.relevant, shown["relevant"] ?: PHONE_SECTION, null)
            }
            if (subs.shorts.isNotEmpty()) {
                add(PhoneEntry.Heading("shorts title", shortsTitle)) // theme-check: ok: a list key
                add(PhoneEntry.Shorts("shorts", subs.shorts))
            }
            if (page.grid.isNotEmpty()) add(PhoneEntry.Heading("latest title", latestTitle)) // theme-check: ok: a list key
        }
        val keys = uniqueKeys(page.grid.map { it.uniqueKey() })
        page.grid.forEachIndexed { i, item ->
            add(
                when {
                    item.kind == YtKind.CHANNEL -> PhoneEntry.Channel(keys[i], item)
                    page.shortsOnly -> PhoneEntry.Short(keys[i], item, page.grid)
                    else -> PhoneEntry.Video(keys[i], item, page.grid, small)
                }
            )
        }
    })
}
