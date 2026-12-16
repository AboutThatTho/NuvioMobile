package com.nuvio.app.features.player.dualscreen.avatar

import java.util.Calendar

/**
 * Nuvitar rewards, Xbox 360 avatar-award style: outfits, stages, moves and colour packs that unlock by levelling up,
 * earning a badge, the time of year, or spending Screen Cred in the Cred Store. Spending never lowers your Screen
 * Cred score (it's a gamerscore). The TV keeps track; the Thor shows what the TV says is unlocked.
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

    private val BADGE_TITLES = mapOf(
        "night" to "Night Owl", "binge3" to "Just One More", "binge6" to "Binge Mode", "party1" to "Watch Party",
        "streak3" to "On a Roll", "shows10" to "Explorer", "hours100" to "Centurion",
    )

    /** On the Thor, the TV decides what's unlocked; this is its list (from the last "me"). */
    fun unlocked(r: Reward?, unlockedIds: Set<String>): Boolean = r == null || r.id in unlockedIds || inSeason(r)

    fun howToGet(r: Reward): String = listOfNotNull(
        r.level?.let { "Reach level $it" },
        r.badge?.let { "Earn \"${BADGE_TITLES[it] ?: it}\"" },
        r.seasonLabel,
        r.cost?.let { "$it Cred in the store on your TV" },
    ).joinToString(" · ")

    fun lookAllowed(look: Avatar3DLook, unlockedIds: Set<String>): Boolean =
        listOf(look.head, look.body, look.legs, look.feet).all { unlocked(forOutfit(it), unlockedIds) } &&
            (look.hair.lowercase() !in AvatarColors.WILD_HAIR || unlocked(forColours("wildhair"), unlockedIds)) &&
            (look.colors.values.none { it.lowercase() in NEON } || unlocked(forColours("neon"), unlockedIds))
}
