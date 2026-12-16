package com.nuvio.app.features.player.dualscreen.avatar

import android.content.Context
import org.json.JSONObject
import kotlin.random.Random

/** One outfit's pieces (head, body, legs, feet), from the bundled CC0 Quaternius character packs. */
data class Outfit(val id: String, val pack: String, val name: String, val parts: Map<String, Part>) {
    /** [face]: the cartoon eyes and smile riding on the head bone; [shadow]: the soft floor shadow (body only). */
    data class Part(val node: String, val materials: List<String>, val colors: Map<String, String>, val face: String? = null, val shadow: String? = null)

    val label: String get() = name.replace('_', ' ').replace("Casual 2", "Casual").replace("SciFi", "Sci-fi")
}

/**
 * A full-body 3D avatar: which outfit each body slot comes from, and the colours (skin, hair, eyes, eyebrows, and
 * any clothing colour, keyed "slot:material"). Small enough to travel in a Watch Together presence message.
 */
data class Avatar3DLook(
    val head: String = "Male/Casual_Hoodie",
    val body: String = "Male/Casual_Hoodie",
    val legs: String = "Male/Casual_Hoodie",
    val feet: String = "Male/Casual_Hoodie",
    val skin: String = "#e8b996",
    val hair: String = "#3b2418",
    val eyes: String = "#3b2416",
    val brows: String = "#2a1a12",
    val colors: Map<String, String> = emptyMap(),
) {
    fun slot(slot: String): String = when (slot) { "head" -> head; "body" -> body; "legs" -> legs; else -> feet }

    fun withSlot(slot: String, outfit: String): Avatar3DLook = when (slot) {
        "head" -> copy(head = outfit)
        "body" -> copy(body = outfit, colors = colors.filterKeys { !it.startsWith("body:") })
        "legs" -> copy(legs = outfit, colors = colors.filterKeys { !it.startsWith("legs:") })
        else -> copy(feet = outfit, colors = colors.filterKeys { !it.startsWith("feet:") })
    }

    fun toJson(): JSONObject = JSONObject()
        .put("v", 2).put("head", head).put("body", body).put("legs", legs).put("feet", feet)
        .put("skin", skin).put("hair", hair).put("eyes", eyes).put("brows", brows)
        .put("colors", JSONObject(colors as Map<*, *>))

    companion object {
        fun fromJson(j: JSONObject?): Avatar3DLook? {
            if (j == null || j.optInt("v") != 2) return null
            val known = AvatarCatalog.outfits.keys
            fun pick(key: String, d: String) = j.optString(key).takeIf { it in known || known.isEmpty() } ?: d
            val d = Avatar3DLook()
            val c = j.optJSONObject("colors")
            return Avatar3DLook(
                head = pick("head", d.head), body = pick("body", d.body), legs = pick("legs", d.legs), feet = pick("feet", d.feet),
                skin = j.optString("skin", d.skin), hair = j.optString("hair", d.hair), eyes = j.optString("eyes", d.eyes), brows = j.optString("brows", d.brows),
                colors = c?.keys()?.asSequence()?.associateWith { c.optString(it) }.orEmpty(),
            )
        }

        fun fromJsonString(text: String?): Avatar3DLook? = runCatching { fromJson(JSONObject(text ?: return null)) }.getOrNull()

        /** A random avatar whose pieces come from one pack, so it looks put together. */
        fun random(seed: Long = System.nanoTime(), pack: String? = null): Avatar3DLook {
            val r = Random(seed)
            val p = pack ?: if (r.nextBoolean()) "Male" else "Female"
            // Rewards (King, Spacesuit…) are earned, so random looks leave them out.
            val outfits = AvatarCatalog.outfits.values.filter { it.pack == p && NuvitarRewards.forOutfit(it.id) == null }.map { it.id }.ifEmpty { listOf("Male/Casual_Hoodie") }
            val main = outfits[r.nextInt(outfits.size)]
            fun maybe() = if (r.nextInt(3) == 0) outfits[r.nextInt(outfits.size)] else main
            return Avatar3DLook(
                head = outfits[r.nextInt(outfits.size)], body = main, legs = maybe(), feet = maybe(),
                skin = AvatarColors.SKIN[r.nextInt(AvatarColors.SKIN.size)],
                hair = AvatarColors.HAIR[r.nextInt(8)],
                eyes = AvatarColors.EYES[r.nextInt(AvatarColors.EYES.size)],
                brows = "#2a1a12",
            )
        }

        /** "Choose a Nuvitar as a starting point": a varied line-up. */
        fun startingPoints(): List<Avatar3DLook> = (0 until 8).map { i -> random(seed = 1_000L + i * 7919L, pack = if (i % 2 == 0) "Male" else "Female") }
    }
}

object AvatarColors {
    val SKIN = listOf("#f8e1d4", "#f1cdb4", "#e8b996", "#dda37e", "#c99a6b", "#b97f55", "#a06a43", "#7e4e31", "#5e3923", "#3e2618")
    val HAIR = listOf("#1c1a1a", "#3b2418", "#6a4428", "#8c3b22", "#c8622b", "#e3c16f", "#ede6d3", "#9c9c9c", "#2f7fff", "#ff4fa3", "#8b54e8", "#5fe0b7")
    val EYES = listOf("#3b2416", "#6b4226", "#8e7340", "#4c8c4a", "#3d7bd9", "#8a9aa8", "#c98a1e", "#8a5cc7")
    val CLOTHES = listOf(
        "#1e2a44", "#c8283b", "#2f5bd3", "#2e6b3f", "#e3b232", "#3a3d44", "#ededed", "#f07a2b",
        "#b39deb", "#1f9c9c", "#7a2333", "#ff5fa8", "#111111", "#6b4a2b", "#9fd3ff", "#c6e377",
    )
    /** The last four hair colours come with the "Wild Hair Colours" reward. */
    val WILD_HAIR: Set<String> get() = HAIR.drop(8).map { it.lowercase() }.toSet()
    val HAIR_MATERIALS = setOf("Hair", "Hair_Black", "Hair_Blond", "Hair_Brown", "Hair_White", "Moustache")
    val SKIN_MATERIALS = setOf("Skin", "Skin_Darker")
    /** Not clothes: picked under their own headings, or left as they are (metal, visor…). */
    /** The baked face and shadow (Option D): only the iris takes a colour (the eye colour). */
    val FACE_MATERIALS = setOf("Eye_White", "Iris", "Pupil", "Eye_Shine", "Mouth", "Shadow")
    val FIXED_MATERIALS = HAIR_MATERIALS + SKIN_MATERIALS + FACE_MATERIALS + setOf("Eye", "Eyebrows", "Metal", "Metal_Dark", "Visor", "Gold", "Earrings", "SciFi_Light", "SciFi_Light_Accent")
}

/** The outfits that ship with the app (assets/thor_avatar/catalog.json). */
object AvatarCatalog {
    var outfits: Map<String, Outfit> = emptyMap()
        private set

    fun load(context: Context) {
        if (outfits.isNotEmpty()) return
        outfits = runCatching {
            val j = JSONObject(context.assets.open("thor_avatar/catalog.json").bufferedReader().readText())
            j.keys().asSequence().associateWith { id ->
                val o = j.getJSONObject(id)
                val parts = o.getJSONObject("parts")
                Outfit(
                    id = id, pack = o.getString("pack"), name = o.getString("name"),
                    parts = parts.keys().asSequence().associateWith { slot ->
                        val p = parts.getJSONObject(slot)
                        val mats = p.getJSONArray("materials").let { a -> (0 until a.length()).map { a.getString(it) } }
                        val cols = p.optJSONObject("colors")
                        Outfit.Part(
                            p.getString("node"), mats, cols?.keys()?.asSequence()?.associateWith { cols.getString(it) }.orEmpty(),
                            face = p.optString("face").ifBlank { null }, shadow = p.optString("shadow").ifBlank { null },
                        )
                    },
                )
            }
        }.getOrDefault(emptyMap())
    }

    fun byPack(pack: String): List<Outfit> = outfits.values.filter { it.pack == pack }.sortedBy { it.name }

    /** Clothing colours you can change on [slot]'s piece. */
    fun clothingMaterials(look: Avatar3DLook, slot: String): List<String> =
        outfits[look.slot(slot)]?.parts?.get(slot)?.materials.orEmpty().filter { it !in AvatarColors.FIXED_MATERIALS }.distinct()

    fun defaultColor(look: Avatar3DLook, slot: String, material: String): String =
        outfits[look.slot(slot)]?.parts?.get(slot)?.colors?.get(material) ?: "#888888"
}


/**
 * Nuvitar proportions (Option D, "big head"): head bone scaled up, legs shortened. The eyes and smile are baked into
 * the models on the head bone, so they grow with it.
 */
object NuvitarStyle {
    const val HEAD_SCALE = 1.7f
    const val LEG_SCALE = 0.82f
    val LEG_BONES = setOf("UpperLeg.L", "UpperLeg.R", "LowerLeg.L", "LowerLeg.R")
}

/** Backdrops for Watch Together (and the Nuvitar pages): painted scenes and colour stages, in assets/thor_avatar/stages. */
object NuvitarStages {
    data class Stage(val id: String, val label: String, val light: Boolean, val scene: Boolean)

    val ALL = listOf(
        Stage("white", "White Stage", light = true, scene = false),
        Stage("theater", "Movie Theater", light = false, scene = true),
        Stage("rooftop", "Rooftop at Night", light = false, scene = true),
        Stage("beach", "Sunset Beach", light = false, scene = true),
        Stage("arcade", "Neon Arcade", light = false, scene = true),
        Stage("livingroom", "Living Room", light = false, scene = true),
        Stage("space", "Deep Space", light = false, scene = true),
        Stage("campfire", "Campfire", light = false, scene = true),
        Stage("snow", "Snow Day", light = true, scene = true),
        Stage("holiday", "Holiday Lights", light = false, scene = true),
        Stage("midnight", "Midnight", light = false, scene = false),
        Stage("sky", "Sky", light = true, scene = false),
        Stage("mint", "Mint", light = true, scene = false),
        Stage("peach", "Peach", light = true, scene = false),
        Stage("lavender", "Lavender", light = true, scene = false),
        Stage("rose", "Rose", light = true, scene = false),
        Stage("gold", "Gold", light = true, scene = false),
    )
    const val DEFAULT = "white"

    fun of(id: String?): Stage = ALL.firstOrNull { it.id == id } ?: ALL.first()

    private val cache = android.util.LruCache<String, android.graphics.Bitmap>(6)

    /** The stage picture ([thumb]: small, for pickers). */
    fun bitmap(context: Context, id: String, thumb: Boolean = false): android.graphics.Bitmap? {
        val key = id + if (thumb) ":t" else ""
        cache.get(key)?.let { return it }
        return runCatching {
            context.assets.open("thor_avatar/stages/${of(id).id}.jpg").use {
                android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = if (thumb) 8 else 1 })
            }
        }.getOrNull()?.also { cache.put(key, it) }
    }
}
