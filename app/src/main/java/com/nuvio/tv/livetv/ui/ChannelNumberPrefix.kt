package com.nuvio.tv.livetv.ui

/** Numbers that are part of a channel's name even at three digits ("360 Sports", "247 News"). */
private val NAME_NUMBERS = setOf("247", "360", "365")

/** Bare networks: "101 FOX" and "205 FOX" are often two different local stations, so the number stays. */
private val NETWORKS = setOf("abc", "cbs", "nbc", "fox", "pbs", "cw", "thecw", "univision", "telemundo", "mynetworktv", "channel")
private val QUALITY_WORDS = setOf("hd", "fhd", "uhd", "sd", "4k", "8k", "hevc", "raw", "backup", "bk", "bkp", "alt")

/**
 * A lowercase channel name without the provider's channel number in front: "101 espn", "7. espn"
 * and "205 | espn" all give "espn". A number that belongs to the name stays: one or two digits
 * with only a space after them ("5 usa", "24 kitchen"), years ("1990 hits"), and anything where no
 * name would be left. Numbers further on are never touched, so "sky sports 1" keeps its 1.
 */
internal fun withoutChannelNumber(name: String): String {
    var start = 0
    while (start < name.length && name[start].isWhitespace()) start++
    var end = start
    while (end < name.length && name[end] in '0'..'9') end++
    val digits = end - start
    if (digits !in 1..4) return name
    var at = end
    while (at < name.length && name[at].isWhitespace()) at++
    if (at >= name.length) return name
    val mark = name[at]
    val spaced = at + 1 < name.length && name[at + 1].isWhitespace()
    val marked = mark == '|' || spaced && (mark == '.' || mark == ')' || digits >= 3 && (mark == ':' || mark == '-'))
    val number = name.substring(start, end)
    val plain = at > end && (digits == 3 && number !in NAME_NUMBERS || digits == 4 && number.take(2) != "19" && number.take(2) != "20")
    if (!marked && !plain) return name
    val rest = name.substring(if (marked) at + 1 else at).trimStart()
    if (rest.none { it.isLetter() }) return name
    val words = rest.split(' ', '(', ')', '[', ']').filter { it.isNotEmpty() && it !in QUALITY_WORDS }
    return if (words.isEmpty() || words.joinToString("") in NETWORKS) name else rest
}
