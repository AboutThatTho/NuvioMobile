package com.nuvio.tv.thor.avatar

import java.util.Calendar

/**
 * Nuvitar rewards, Xbox 360 avatar-award style: outfits, stages, moves and colour packs that unlock by levelling up,
 * earning a badge, the time of year, or spending Screen Cred in the Cred Store. Spending never lowers your Screen
 * Cred score (it's a gamerscore); you spend from a balance that is your Screen Cred minus what you've bought.
 */
object NuvitarRewards {
    enum class Kind(val label: String) { Outfit("Outfit"), Stage("Stage"), Move("Move"), Colours("Colours") }

    data class Reward(
        val id: String,
        val name: String,
        val kind: Kind,
        /** What it unlocks: an outfit id, stage id, animation name or colour pack id. */
        val value: String,
        val level: Int? = null,
        val badge: String? = null,
        val cost: Int? = null,
        /** Months (1-12) when it's free for everyone. */
        val months: Set<Int> = emptySet(),
        val seasonLabel: String? = null,
    )

    val ALL = listOf(
        Reward("outfit:Male/King", "Royal Robes", Kind.Outfit, "Male/King", level = 10, cost = 200),
        Reward("outfit:Male/Spacesuit", "Spacesuit", Kind.Outfit, "Male/Spacesuit", badge = "hours100", cost = 150),
        Reward("outfit:Female/SciFi", "Star Pilot", Kind.Outfit, "Female/SciFi", badge = "shows10", cost = 120),
        Reward("outfit:Male/Swat", "Tactical Gear", Kind.Outfit, "Male/Swat", cost = 100),
        Reward("outfit:Female/Witch", "Witch", Kind.Outfit, "Female/Witch", cost = 80, months = setOf(10), seasonLabel = "Free all October"),
        Reward("outfit:Female/Medieval", "Medieval", Kind.Outfit, "Female/Medieval", cost = 80),
        Reward("outfit:Male/Punk", "Punk (style A)", Kind.Outfit, "Male/Punk", cost = 60),
        Reward("outfit:Female/Punk", "Punk (style B)", Kind.Outfit, "Female/Punk", cost = 60),
        Reward("outfit:Male/Farmer", "Farmer", Kind.Outfit, "Male/Farmer", cost = 40),
        Reward("stage:holiday", "Holiday Lights", Kind.Stage, "holiday", cost = 75, months = setOf(12), seasonLabel = "Free all December"),
        Reward("stage:snow", "Snow Day", Kind.Stage, "snow", cost = 50, months = setOf(12, 1, 2), seasonLabel = "Free in winter"),
        Reward("stage:space", "Deep Space", Kind.Stage, "space", level = 15, cost = 120),
        Reward("stage:arcade", "Neon Arcade", Kind.Stage, "arcade", badge = "binge3", cost = 60),
        Reward("stage:campfire", "Campfire", Kind.Stage, "campfire", badge = "party1", cost = 50),
        Reward("stage:rooftop", "Rooftop at Night", Kind.Stage, "rooftop", badge = "night", cost = 40),
        Reward("stage:beach", "Sunset Beach", Kind.Stage, "beach", badge = "streak3", cost = 40),
        Reward("stage:gold", "Gold", Kind.Stage, "gold", level = 5, cost = 20),
        Reward("move:Roll", "Roll", Kind.Move, "Roll", badge = "binge6", cost = 30),
        Reward("move:Punch_Right", "Jab", Kind.Move, "Punch_Right", badge = "party1", cost = 25),
        Reward("move:Run", "Run", Kind.Move, "Run", level = 3, cost = 20),
        Reward("move:HitRecieve", "Oof", Kind.Move, "HitRecieve", cost = 15),
        Reward("colours:wildhair", "Wild Hair Colours", Kind.Colours, "wildhair", level = 4, cost = 25),
        Reward("colours:neon", "Neon Clothes", Kind.Colours, "neon", cost = 40),
    )

    private val byValue = ALL.associateBy { it.kind to it.value }

    fun reward(id: String): Reward? = ALL.firstOrNull { it.id == id }
    fun forOutfit(outfit: String): Reward? = byValue[Kind.Outfit to outfit]
    fun forStage(stage: String): Reward? = byValue[Kind.Stage to stage]
    fun forMove(move: String): Reward? = byValue[Kind.Move to move]
    fun forColours(pack: String): Reward? = byValue[Kind.Colours to pack]

    /** Colours that come with the "neon" pack. */
    val NEON = listOf("#39ff14", "#ff073a", "#00f0ff", "#ff00e5", "#fff01f", "#ff7f00", "#7d00ff", "#00ff9f")

    fun inSeason(r: Reward): Boolean = Calendar.getInstance().get(Calendar.MONTH) + 1 in r.months

    /** Unlocked for this profile: bought, earned (level or badge), in season, or not a reward at all. */
    fun unlocked(r: Reward?, p: AvatarProfile): Boolean {
        if (r == null) return true
        return r.id in p.owned || (r.level != null && p.level >= r.level) || (r.badge != null && r.badge in p.badges) || inSeason(r)
    }

    fun outfitUnlocked(outfit: String, p: AvatarProfile) = unlocked(forOutfit(outfit), p)
    fun stageUnlocked(stage: String, p: AvatarProfile) = unlocked(forStage(stage), p)
    fun moveUnlocked(move: String, p: AvatarProfile) = unlocked(forMove(move), p)
    fun coloursUnlocked(pack: String, p: AvatarProfile) = unlocked(forColours(pack), p)

    /** Screen Cred you can spend: everything earned minus what you've bought. */
    fun balance(p: AvatarProfile): Int = p.screenCred - p.owned.sumOf { reward(it)?.cost ?: 0 }

    /** How to get it, in a few words. */
    fun howToGet(r: Reward): String = listOfNotNull(
        r.level?.let { "Reach level $it" },
        r.badge?.let { b -> AvatarStore.badge(b)?.let { "Earn \"${it.title}\"" } },
        r.seasonLabel,
        r.cost?.let { "$it Cred in the store" },
    ).joinToString(" · ")

    /** Every reward unlocked right now (ids), for the Thor and the phone page. */
    fun unlockedIds(p: AvatarProfile): List<String> = ALL.filter { unlocked(it, p) }.map { it.id }

    /** Is everything this look uses unlocked? */
    fun lookAllowed(look: Avatar3DLook, p: AvatarProfile): Boolean =
        listOf(look.head, look.body, look.legs, look.feet).all { outfitUnlocked(it, p) } &&
            (look.hair.lowercase() !in AvatarColors.WILD_HAIR || coloursUnlocked("wildhair", p)) &&
            (look.colors.values.none { it.lowercase() in NEON } || coloursUnlocked("neon", p))
}
