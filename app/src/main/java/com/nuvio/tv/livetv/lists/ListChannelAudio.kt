package com.nuvio.tv.livetv.lists

import com.nuvio.tv.domain.model.Stream

/**
 * Which sources have sound in the viewer's language, read from what they say about themselves (many anime releases are
 * the original with subtitles). [BEST]: says so, or can't be told apart from the usual release. [UNSURE]: says nothing,
 * for a title where that often means the original. [OTHER]: only another language, or subtitled only.
 */
internal object ListChannelAudio {
    const val BEST = 0
    const val UNSURE = 1
    const val OTHER = 2

    private class Language(val code: String, val names: String, val flags: List<String>)

    private val LANGUAGES = listOf(
        Language("en", "english|eng", listOf("🇬🇧", "🇺🇸")),
        Language("ja", "japanese|jpn|jap", listOf("🇯🇵")),
        Language("ko", "korean|kor", listOf("🇰🇷")),
        Language("zh", "chinese|mandarin|cantonese|chi|zho", listOf("🇨🇳", "🇹🇼", "🇭🇰")),
        Language("fr", "french|truefrench|vff|vfq|vfi|fre|fra", listOf("🇫🇷")),
        Language("es", "spanish|castellano|español|espanol|latino|spa|esp", listOf("🇪🇸", "🇲🇽")),
        Language("de", "german|deutsch|ger|deu", listOf("🇩🇪")),
        Language("it", "italian|italiano|ita", listOf("🇮🇹")),
        Language("pt", "portuguese|portugues|português|dublado", listOf("🇵🇹", "🇧🇷")),
        Language("pl", "polish|lektor", listOf("🇵🇱")),
        Language("ru", "russian|rus", listOf("🇷🇺")),
        Language("uk", "ukrainian|ukr", listOf("🇺🇦")),
        Language("hi", "hindi|hin", listOf("🇮🇳")),
        Language("ta", "tamil", emptyList()),
        Language("te", "telugu", emptyList()),
        Language("tr", "turkish|turkce|türkçe", listOf("🇹🇷")),
        Language("cs", "czech|cze", listOf("🇨🇿")),
        Language("nl", "dutch", listOf("🇳🇱")),
        Language("ar", "arabic", listOf("🇸🇦")),
        Language("he", "hebrew|heb", listOf("🇮🇱")),
        Language("hu", "hungarian|hun", listOf("🇭🇺")),
        Language("sv", "swedish|swe", listOf("🇸🇪")),
        Language("vi", "vietnamese", listOf("🇻🇳")),
        Language("th", "thai", listOf("🇹🇭")),
    )
    private val SAID = LANGUAGES.map { it to Regex("\\b(?:${it.names})\\b") }
    private val ANY = LANGUAGES.joinToString("|") { it.names }
    /** Dubs of these are the ones where a source that says nothing is usually the original. */
    private val DUBBED_FROM = setOf("ja", "ko", "zh")

    private val SEPARATORS = Regex("[\\s._\\-\\[\\](){}|/,&+:·]+")
    /** "English subs", "Multi-Subs", "Subs: English French": languages to read, not to hear. */
    private val SUBTITLES = Regex("\\b(?:$ANY|multi|multiple)(?: (?:hard|soft))? ?sub(?:s|bed|title|titles|titled)?\\b|\\bsub(?:s|titles?)(?: (?:$ANY|multi))+\\b")
    private val SUBTITLED_ONLY = Regex("\\b(?:subbed|subs? only|hard ?sub(?:s|bed)?|soft ?sub(?:s|bed)?|raws?|subsplease|horriblesubs)\\b|\\b(?:eng|english) sub(?:s|bed)?\\b")
    private val FOREIGN_SUBTITLED = Regex("\\b(?:vostfr|vost|legendado|napisy)\\b")
    private val DUB = Regex("\\bdub(?:s|bed)?\\b")
    private val DUAL = Regex("\\bdual(?: ?audio)?\\b")
    private val MULTI = Regex("\\bmulti(?: ?audio)?\\b")

    private class Said(val languages: Set<String>, val subtitledOnly: Boolean, val foreignSubtitled: Boolean, val dub: Boolean, val dual: Boolean, val multi: Boolean)

    /** Each of [streams]' place for a viewer who wants to hear one of [wanted] (language codes; none: no preference). */
    fun places(streams: List<Stream>, title: String, wanted: List<String>): IntArray {
        val codes = wanted.mapNotNull(::codeOf).distinct()
        if (codes.isEmpty()) return IntArray(streams.size)
        val name = title.substringBefore(" · ").lowercase().split(SEPARATORS).filter { it.isNotEmpty() }.joinToString(" ")
        val said = streams.map { read(it, name) }
        val usual = codes.first() == "en" && said.none { it.showsOriginal(codes) }
        return IntArray(streams.size) { i ->
            when (hears(said[i], codes)) {
                true -> BEST
                false -> OTHER
                null -> if (usual) BEST else UNSURE
            }
        }
    }

    /** True: has it. False: has something else. Null: doesn't say. */
    private fun hears(said: Said, wanted: List<String>): Boolean? = when {
        said.languages.any { it in wanted } -> true
        (said.dual || said.multi) && (said.languages - DUBBED_FROM).isEmpty() -> true
        said.dub && said.languages.isEmpty() && "en" in wanted -> true
        said.subtitledOnly && "ja" in wanted -> true
        said.languages.isNotEmpty() || said.subtitledOnly || said.foreignSubtitled -> false
        else -> null
    }

    /** One release like this among the sources, and the ones that say nothing are likely the original too. */
    private fun Said.showsOriginal(wanted: List<String>): Boolean =
        subtitledOnly || ((dub || dual) && languages.all { it in wanted || it in DUBBED_FROM })

    private fun read(stream: Stream, name: String): Said {
        var text = listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename)
            .joinToString(" ").lowercase().replace(SEPARATORS, " ")
        // The French Dispatch isn't French.
        if (name.isNotEmpty()) text = text.replace(Regex("\\b${Regex.escape(name)}\\b"), " ")
        val subtitledOnly = SUBTITLED_ONLY.containsMatchIn(text)
        val heard = text.replace(SUBTITLES, " ")
        return Said(
            languages = SAID.filter { (language, names) -> names.containsMatchIn(heard) || language.flags.any { it in heard } }.mapTo(HashSet()) { it.first.code },
            subtitledOnly = subtitledOnly,
            foreignSubtitled = FOREIGN_SUBTITLED.containsMatchIn(text),
            dub = DUB.containsMatchIn(heard),
            dual = DUAL.containsMatchIn(heard),
            multi = MULTI.containsMatchIn(heard),
        )
    }

    /** "eng", "en-US" and "en" are one; a language not in the list keeps its own code, so nothing matches it by mistake. */
    private fun codeOf(language: String): String? {
        val short = language.trim().lowercase().substringBefore('-').substringBefore('_').ifEmpty { return null }
        if (short.length == 2) return short
        return LANGUAGES.firstOrNull { short in it.names.split('|') }?.code
            ?: java.util.Locale.getISOLanguages().firstOrNull { runCatching { java.util.Locale(it).isO3Language }.getOrNull() == short }
            ?: short
    }
}
