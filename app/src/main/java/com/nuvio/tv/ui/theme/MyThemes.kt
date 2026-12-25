package com.nuvio.tv.ui.theme

import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.domain.model.ThemeChoice
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A theme someone made (docs/THEME_FILES.md), added to this profile. */
data class MyTheme(val id: String, val theme: UserTheme) : ThemeChoice {
    override val key get() = PREFIX + id

    companion object {
        const val PREFIX = "mine:"
    }
}

/** A profile's added themes as one saved text, which syncs with the rest of its appearance settings. */
object MyThemes {
    const val MOST = 12

    fun decode(saved: String?): List<MyTheme> {
        val list = saved?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() } as? JsonArray ?: return emptyList()
        return list.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            MyTheme(id, ThemeFile.read(o["theme"]?.toString() ?: return@mapNotNull null)?.theme ?: return@mapNotNull null)
        }.distinctBy { it.id }.take(MOST)
    }

    fun encode(themes: List<MyTheme>): String =
        JsonArray(themes.map { t -> buildJsonObject { put("id", t.id); put("theme", ThemeFile.toJson(t.theme)) } }).let { Json.encodeToString(JsonElement.serializer(), it) }

    /**
     * [themes] with [new] in it, and the entry it became. One of the same name and maker is an update: it keeps its place, and
     * stays in use. Null: there is no room.
     */
    fun add(themes: List<MyTheme>, new: UserTheme, id: String): Pair<List<MyTheme>, MyTheme>? {
        val old = themes.firstOrNull { it.theme.name == new.name && it.theme.author == new.author }
        if (old == null && themes.size >= MOST) return null
        val entry = MyTheme(old?.id ?: id, new)
        return (if (old == null) themes + entry else themes.map { if (it.id == old.id) entry else it }) to entry
    }

    /** The theme saved as [key]: a built-in one, one of [themes], or Classic for one that is gone. */
    fun choice(key: String?, themes: List<MyTheme>): ThemeChoice = themes.firstOrNull { it.key == key } ?: AppSkin.of(key)
}
