package com.nuvio.tv.livetv.sports

import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.sports.SportsCatalog.hasWord
import com.nuvio.tv.livetv.sports.SportsCatalog.norm
import com.nuvio.tv.livetv.sports.SportsMatcher.Terms
import com.nuvio.tv.livetv.sports.SportsMatcher.Companion.GENERIC_EVENT_WORDS
import com.nuvio.tv.livetv.sports.SportsMatcher.Companion.HOUR
import com.nuvio.tv.livetv.sports.SportsMatcher.Companion.MATCHUP
import com.nuvio.tv.livetv.sports.SportsMatcher.Companion.NAME_NOISE
import com.nuvio.tv.livetv.sports.SportsMatcher.Companion.NAME_PREFIX
import com.nuvio.tv.livetv.sports.SportsMatcher.Companion.cleanTitle
import com.nuvio.tv.livetv.sports.SportsMatcher.Companion.teamTerms

/** A wrestling show's own title: starts with one of the league's names, or names the promotion. */
internal fun SportsMatcher.wrestlingTitle(title: String, league: League): Boolean {
    val t = norm(title)
    if (listOf("wwe", "aew", "tna", "njpw", "all elite wrestling", "impact wrestling").any { hasWord(t, it) }) return true
    val start = t.trim()
    return league.guideWords.any { w ->
        val n = norm(w).trim()
        start == n || start.startsWith("$n ") || start.startsWith("friday night $n") || start.startsWith("monday night $n")
    }
}
/** A channel name without "US:" and quality words, for comparing with show titles. */
internal fun SportsMatcher.nameNorm(name: String): String =
    norm(name.replace(NAME_PREFIX, "")).replace(NAME_NOISE, " ").replace(Regex(" +"), " ")
/**
 * Not a real broadcast of a game or show: a 24/7 channel, a block of 6 hours or more, or a
 * listing that's just the channel's own name ("CINE PRO NXT" on CINE PRO NXT). With [gameChannels], a
 * channel named after its game ("BIG10+ 04: FDU at Indiana") may repeat that name in its guide.
 */
internal fun SportsMatcher.fillerOrLoop(ch: LiveChannel, p: EpgProgram, gameChannels: Boolean = false): Boolean {
    if (com.nuvio.tv.livetv.data.LiveTvPosterResolver.is247(ch)) return true
    if (p.stopMs - p.startMs >= 6 * HOUR) return true
    val t = nameNorm(cleanTitle(p.title)).trim()
    val c = nameNorm(ch.name).trim()
    if (t.isEmpty() || c.isEmpty()) return t.isEmpty()
    val matchup = MATCHUP.containsMatchIn(" " + norm(p.title.replace("@", " at ")).trim() + " ")
    if (t == c) return !(gameChannels && matchup)
    // A team's own channel ("ATLANTA HAWKS") showing its game ("Atlanta Hawks @ Orlando
    // Magic"): a real game, not the channel's name repeated.
    if (matchup) return false
    // The listing repeats the whole (multi-word) channel name: filler ("CINE PRO NXT").
    return c.contains(' ') && c.length >= 8 && " $t ".contains(" $c ")
}
/** [termsFor], with what the teams and the competition are called in the guide's other languages. */
internal fun SportsMatcher.termsInGuideLanguages(ev: SportsEvent): Terms {
    val terms = termsFor(ev)
    val league = SportsCatalog.league(ev.leagueId) ?: return terms
    val away = ev.away?.takeIf { terms.twoTeams }?.let { foreign.team(it.team, league) }
    val home = ev.home?.takeIf { terms.twoTeams }?.let { foreign.team(it.team, league) }
    return terms.with(away, home, foreign.league(league.id))
}
internal fun SportsMatcher.termsFor(ev: SportsEvent): Terms {
    val league = SportsCatalog.league(ev.leagueId)
    val leagueWords = league?.guideWords.orEmpty().map { norm(it).trim() }.filter { it.length >= 2 }
    val away = ev.away
    val home = ev.home
    if (league != null && away != null && home != null) return teamTerms(league, away.team, home.team, leagueWords)
    // A wrestling show: its own name ("RAW #1743" -> "raw", "SmackDown", "NXT"), so a channel
    // called "LIVE EVENT 01 - WWE Monday Night RAW" is found.
    if (league?.sport == Sport.WRESTLING) {
        val show = norm(wrestlingHeadline(ev.title)).trim()
        val words = listOf(show).filter { it.length >= 3 }
        if (words.isNotEmpty()) return Terms(emptyList(), emptyList(), emptyList(), emptyList(), null, null, leagueWords, words, (words + leagueWords).distinct())
    }
    // One event (a race, a fight card, a tournament): its own words ("mexico city", "pantoja").
    val core = norm(ev.title).trim()
        .split(" vs ", " v ", " at ")
        .flatMap { part -> listOf(part.trim()) + part.trim().split(' ').filter { it.length >= 5 } }
        .map { it.trim() }
        .filter { it.length >= 4 && it !in GENERIC_EVENT_WORDS && leagueWords.none { lw -> lw == it } }
        .distinct()
        .take(8)
    // A fight ("Canelo Álvarez vs Christian Mbilli"): event channels are named after the two
    // fighters and rarely say "Boxing", so naming both is enough.
    val fight = if (league?.sport == Sport.FIGHTING) SportsCatalog.fightSides(ev.title) else null
    return Terms(
        emptyList(), emptyList(), emptyList(), emptyList(), null, null, leagueWords, core,
        (core + leagueWords + fight?.first.orEmpty() + fight?.second.orEmpty()).filter { it.length >= 3 }.distinct(),
        fightA = fight?.first.orEmpty(),
        fightB = fight?.second.orEmpty()
    )
}
