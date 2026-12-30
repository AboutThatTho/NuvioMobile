package com.nuvio.tv.livetv.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.OwnBackups
import com.nuvio.tv.livetv.model.PlaylistSource

/** A playlist id (they are random UUIDs). */
private val PLAYLIST_ID = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

/**
 * A playlist's group is known by its name alone while one playlist is on, and as "<playlist id>::<name>" with two or more
 * (see [LiveTvRepository.buildChannels]). Everything saved for a group goes by that id, so turning on a second playlist
 * (an add-on's channels, say) lost it all: hidden groups showed again, stars, locks, names and orders were gone. This
 * writes what is saved the way the channels are about to have it.
 *
 * [owner]: the playlist that names without an id belong to. [single]: the one playlist that is on, whose groups are to go
 * by their names alone; null with two or more.
 */
internal class GroupIdMove(private val owner: String?, private val single: String?, private val playlistIds: Set<String>) {
    fun group(id: String): String {
        if (id.isBlank() || id.startsWith("__") || id.startsWith(ChannelGroup.CUSTOM_PREFIX) || id.startsWith("vod:")) return id
        val prefix = id.substringBefore("::", "")
        val full = if (prefix in playlistIds || PLAYLIST_ID.matches(prefix)) id
            else if (owner == null || owner == single) return id else "$owner::$id"
        return if (single != null) full.removePrefix("$single::") else full
    }

    /** A copy's tag names the group it is in. */
    fun channel(key: String): String =
        ChannelPlacement.groupOf(key)?.let { ChannelPlacement.keyFor(key, group(it)) } ?: key

    /** Two that become one: the one that was saved under the new id already stays. */
    fun <T> keys(map: Map<String, T>, move: (String) -> String): Map<String, T> {
        val out = LinkedHashMap<String, T>()
        map.forEach { (k, v) -> val to = move(k); if (to == k || to !in map) out[to] = v }
        return out
    }

    companion object {
        /** For the lists that are on now, [playlists] in their order; [shown]: the channels until now. */
        fun of(playlists: List<PlaylistSource>, shown: List<LiveChannel>): GroupIdMove? {
            val on = playlists.filter { it.liveEnabled }
            if (on.isEmpty()) return null
            val ids = playlists.mapTo(HashSet()) { it.id }
            // Names alone belong to the playlist whose channels had them; else to the first one, which was there first.
            val owner = shown.firstOrNull { it.groupId == it.group && it.sourceId in ids }?.sourceId
                ?: on.singleOrNull()?.id ?: (on.firstOrNull { !it.isAddon } ?: on.first()).id
            return GroupIdMove(owner, on.singleOrNull()?.id, ids)
        }
    }
}

/** What is saved for groups, for every profile, under the ids they have with [playlists] on (see [GroupIdMove]). */
internal suspend fun LiveTvPreferences.followGroupIds(playlists: List<PlaylistSource>, shown: List<LiveChannel>) {
    val move = GroupIdMove.of(playlists, shown) ?: return
    store.edit { p -> moveGroupIds(p, move) }
}

private fun LiveTvPreferences.moveGroupIds(p: MutablePreferences, move: GroupIdMove) {
    for ((key, value) in p.asMap().toList()) {
        val base = key.name.replace(LiveTvPreferences.PROFILE_SUFFIX, "")
        if (value is Set<*>) {
            val change: (String) -> String = when (base) {
                "hidden_groups", "locked_groups", "favorite_groups" -> move::group
                "hidden_channels" -> move::channel
                else -> continue
            }
            val set = value.filterIsInstance<String>().toSet()
            val moved = set.mapTo(LinkedHashSet()) { change(it) }
            if (moved != set) p[stringSetPreferencesKey(key.name)] = moved // sync-check: ok: written back under the name it already has
            continue
        }
        val raw = value as? String ?: continue
        fun list(change: (String) -> String): String? {
            val old = decodeStringList(raw)
            return old.map(change).distinct().takeIf { it != old }?.let(::encodeStringList)
        }
        fun map(names: (String) -> String, values: (String) -> String = { it }): String? {
            val old = decodeStringMap(raw)
            return move.keys(old, names).mapValues { values(it.value) }.takeIf { it != old }?.let(::encodeStringMap)
        }
        val new: String? = when (base) {
            "favorites", "recent" -> list(move::channel)
            "group_order" -> list(move::group)
            "last_group" -> move.group(raw)
            "last_channel", "previous_channel" -> move.channel(raw)
            "custom_groups" -> {
                val old = decodeCustomGroups(raw)
                old.map { g -> g.copy(channelKeys = g.channelKeys.map(move::channel).distinct()) }.takeIf { it != old }?.let(::encodeCustomGroups)
            }
            "channel_order", "channel_copies" -> {
                val old = decodeListMap(raw)
                move.keys(old, move::group).mapValues { (_, keys) -> keys.map(move::channel).distinct() }
                    .takeIf { it != old }?.let(::encodeListMap)
            }
            in BackupChoiceKeys.names -> {
                val old = decodeListMap(raw)
                OwnBackups.mapKeys(old, move::channel).takeIf { it != old }?.let(::encodeListMap)
            }
            "recent_groups" -> map(move::channel, move::group)
            "group_names" -> map(move::group)
            "channel_names", "channel_logos", "channel_numbers", "epg_overrides", "picture_shapes",
            "channel_quality", "channel_audio", "channel_captions" -> map(move::channel)
            "home_live_rows" -> {
                val old = HomeLiveRow.decode(raw)
                old.map { if (it.kind == HomeLiveRow.KIND_CHANNELS) it.copy(source = move.group(it.source)) else it }
                    .takeIf { it != old }?.let(HomeLiveRow::encode)
            }
            else -> null
        }
        if (new != null && new != raw) p[stringPreferencesKey(key.name)] = new // sync-check: ok: written back under the name it already has
    }
}
