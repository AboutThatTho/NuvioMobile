package com.nuvio.app.features.player.dualscreen.avatar

import org.json.JSONObject
import kotlin.random.Random

/**
 * What an avatar looks like: one choice per feature, by index into the option lists below, so it is small enough to
 * send to a Watch Together party or the Thor and survives option lists growing (unknown indexes fall back to 0).
 */
data class AvatarLook(
    val skin: Int = 3,
    val face: Int = 0,
    val eyes: Int = 0,
    val eyeColor: Int = 0,
    val brows: Int = 0,
    val nose: Int = 0,
    val mouth: Int = 0,
    val hair: Int = 1,
    val hairColor: Int = 1,
    val facialHair: Int = 0,
    val glasses: Int = 0,
    val headwear: Int = 0,
    val top: Int = 0,
    val topColor: Int = 0,
    val backdrop: Int = 0,
    val freckles: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", 1)
        .put("skin", skin).put("face", face).put("eyes", eyes).put("eyeColor", eyeColor).put("brows", brows)
        .put("nose", nose).put("mouth", mouth).put("hair", hair).put("hairColor", hairColor).put("facialHair", facialHair)
        .put("glasses", glasses).put("headwear", headwear).put("top", top).put("topColor", topColor)
        .put("backdrop", backdrop).put("freckles", freckles)

    fun with(feature: AvatarFeature, value: Int): AvatarLook = when (feature) {
        AvatarFeature.Skin -> copy(skin = value)
        AvatarFeature.Face -> copy(face = value)
        AvatarFeature.Eyes -> copy(eyes = value)
        AvatarFeature.EyeColor -> copy(eyeColor = value)
        AvatarFeature.Brows -> copy(brows = value)
        AvatarFeature.Nose -> copy(nose = value)
        AvatarFeature.Mouth -> copy(mouth = value)
        AvatarFeature.Hair -> copy(hair = value)
        AvatarFeature.HairColor -> copy(hairColor = value)
        AvatarFeature.FacialHair -> copy(facialHair = value)
        AvatarFeature.Glasses -> copy(glasses = value)
        AvatarFeature.Headwear -> copy(headwear = value)
        AvatarFeature.Top -> copy(top = value)
        AvatarFeature.TopColor -> copy(topColor = value)
        AvatarFeature.Backdrop -> copy(backdrop = value)
        AvatarFeature.Freckles -> copy(freckles = value)
    }

    fun get(feature: AvatarFeature): Int = when (feature) {
        AvatarFeature.Skin -> skin
        AvatarFeature.Face -> face
        AvatarFeature.Eyes -> eyes
        AvatarFeature.EyeColor -> eyeColor
        AvatarFeature.Brows -> brows
        AvatarFeature.Nose -> nose
        AvatarFeature.Mouth -> mouth
        AvatarFeature.Hair -> hair
        AvatarFeature.HairColor -> hairColor
        AvatarFeature.FacialHair -> facialHair
        AvatarFeature.Glasses -> glasses
        AvatarFeature.Headwear -> headwear
        AvatarFeature.Top -> top
        AvatarFeature.TopColor -> topColor
        AvatarFeature.Backdrop -> backdrop
        AvatarFeature.Freckles -> freckles
    }

    companion object {
        fun fromJson(json: JSONObject?): AvatarLook? {
            if (json == null || !json.has("skin")) return null
            fun pick(key: String, feature: AvatarFeature): Int {
                val value = json.optInt(key, 0)
                return if (value in 0 until feature.count) value else 0
            }
            return AvatarLook(
                skin = pick("skin", AvatarFeature.Skin),
                face = pick("face", AvatarFeature.Face),
                eyes = pick("eyes", AvatarFeature.Eyes),
                eyeColor = pick("eyeColor", AvatarFeature.EyeColor),
                brows = pick("brows", AvatarFeature.Brows),
                nose = pick("nose", AvatarFeature.Nose),
                mouth = pick("mouth", AvatarFeature.Mouth),
                hair = pick("hair", AvatarFeature.Hair),
                hairColor = pick("hairColor", AvatarFeature.HairColor),
                facialHair = pick("facialHair", AvatarFeature.FacialHair),
                glasses = pick("glasses", AvatarFeature.Glasses),
                headwear = pick("headwear", AvatarFeature.Headwear),
                top = pick("top", AvatarFeature.Top),
                topColor = pick("topColor", AvatarFeature.TopColor),
                backdrop = pick("backdrop", AvatarFeature.Backdrop),
                freckles = pick("freckles", AvatarFeature.Freckles),
            )
        }

        fun fromJsonString(text: String?): AvatarLook? = runCatching { fromJson(JSONObject(text ?: return null)) }.getOrNull()

        /** Someone new: a random look that still goes together (hair and brows match, a beard only sometimes). */
        fun random(seed: Long = System.nanoTime()): AvatarLook {
            val r = Random(seed)
            fun any(f: AvatarFeature) = r.nextInt(f.count)
            return AvatarLook(
                skin = any(AvatarFeature.Skin),
                face = any(AvatarFeature.Face),
                eyes = any(AvatarFeature.Eyes),
                eyeColor = any(AvatarFeature.EyeColor),
                brows = any(AvatarFeature.Brows),
                nose = any(AvatarFeature.Nose),
                mouth = r.nextInt(5),
                hair = any(AvatarFeature.Hair),
                hairColor = r.nextInt(8),
                facialHair = if (r.nextInt(3) == 0) 1 + r.nextInt(AvatarFeature.FacialHair.count - 1) else 0,
                glasses = if (r.nextInt(3) == 0) 1 + r.nextInt(AvatarFeature.Glasses.count - 1) else 0,
                headwear = if (r.nextInt(4) == 0) 1 + r.nextInt(AvatarFeature.Headwear.count - 1) else 0,
                top = any(AvatarFeature.Top),
                topColor = any(AvatarFeature.TopColor),
                backdrop = any(AvatarFeature.Backdrop),
                freckles = if (r.nextInt(4) == 0) 1 + r.nextInt(AvatarFeature.Freckles.count - 1) else 0,
            )
        }
    }
}

/** The things you can change, in the order the studio shows them, with the name of each option. */
enum class AvatarFeature(val group: String, val label: String, val options: List<String>, val isColor: Boolean = false) {
    Skin("Body", "Skin tone", listOf("Porcelain", "Fair", "Light", "Warm beige", "Olive", "Tan", "Caramel", "Brown", "Deep brown", "Ebony"), isColor = true),
    Face("Body", "Face shape", listOf("Oval", "Round", "Square", "Heart", "Long", "Soft square")),
    Freckles("Body", "Cheeks", listOf("Clear", "Freckles", "Rosy", "Dimples")),
    Eyes("Face", "Eyes", listOf("Round", "Almond", "Sleepy", "Wide", "Narrow", "Big & bright", "Lashes", "Smiling")),
    EyeColor("Face", "Eye colour", listOf("Brown", "Dark brown", "Hazel", "Green", "Blue", "Grey", "Amber", "Violet"), isColor = true),
    Brows("Face", "Eyebrows", listOf("Natural", "Thick", "Thin", "Arched", "Angled", "Straight", "Bushy", "Raised")),
    Nose("Face", "Nose", listOf("Button", "Straight", "Wide", "Pointed", "Round", "Small")),
    Mouth("Face", "Mouth", listOf("Smile", "Grin", "Smirk", "Calm", "Big laugh", "Tongue out", "Surprised", "Shy")),
    Hair("Hair", "Hairstyle", listOf(
        "Bald", "Short crop", "Buzz", "Spiky", "Side part", "Curly top", "Afro", "Long straight", "Bob",
        "Ponytail", "Top bun", "Mohawk", "Locs", "Waves", "Fringe", "Long curls",
    )),
    HairColor("Hair", "Hair colour", listOf(
        "Black", "Dark brown", "Brown", "Auburn", "Ginger", "Blonde", "Platinum", "Grey",
        "Electric blue", "Hot pink", "Purple", "Mint",
    ), isColor = true),
    FacialHair("Hair", "Facial hair", listOf("None", "Stubble", "Moustache", "Goatee", "Full beard", "Chinstrap", "Handlebar", "Soul patch")),
    Glasses("Extras", "Glasses", listOf("None", "Round", "Square", "Aviators", "Shades", "Cat-eye")),
    Headwear("Extras", "Headwear", listOf("None", "Cap", "Beanie", "Headphones", "Crown", "Bandana", "Cowboy hat", "Beret")),
    Top("Clothes", "Top", listOf("Tee", "Hoodie", "Jacket", "Sweater", "Jersey", "Button shirt", "Tank", "Turtleneck")),
    TopColor("Clothes", "Top colour", listOf(
        "Midnight", "Crimson", "Royal blue", "Forest", "Mustard", "Charcoal", "White", "Tangerine",
        "Lavender", "Teal", "Maroon", "Hot pink",
    ), isColor = true),
    Backdrop("Clothes", "Background", listOf("Cinema", "Sunset", "Ocean", "Aurora", "Neon", "Forest", "Candy", "Gold", "Ice", "Night")),
    ;

    val count: Int get() = options.size
}
