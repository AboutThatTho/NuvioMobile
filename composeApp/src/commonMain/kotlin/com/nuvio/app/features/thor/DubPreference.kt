package com.nuvio.app.features.thor

import com.nuvio.app.features.player.AudioTrack
import com.nuvio.app.features.player.normalizeLanguageCode
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DubMode(val label: String, val blurb: String) {
    Off("Off", "Your normal source and audio settings"),
    Prefer("Prefer", "Pick dubbed sources and English audio; keep playing if there's none"),
    Strict("English only", "No English audio on a source? Try another one"),
    Ask("Ask me", "No English audio on a source? Pause and ask"),
}

/**
 * Prefer English dub: favours sources labeled as English dubs, switches to the English audio track
 * once a source loads, and says why it chose what it did. Source names can be wrong, so the audio
 * tracks are checked after loading too.
 */
object DubPreference {
    private const val KEY = "thor_dub_mode"

    private val mutableMode = MutableStateFlow(DubMode.Off)
    val mode: StateFlow<DubMode> = mutableMode.asStateFlow()

    fun load() {
        mutableMode.value = ThorStore.get(KEY)?.let { saved -> DubMode.entries.firstOrNull { it.name == saved } } ?: DubMode.Off
    }

    fun setMode(mode: DubMode) {
        mutableMode.value = mode
        ThorStore.put(KEY, mode.name)
        checkedKey = null
    }

    fun cycle() = setMode(DubMode.entries[(mode.value.ordinal + 1) % DubMode.entries.size])

    val active: Boolean get() = mode.value != DubMode.Off

    // ---- What happened, for the bottom screen ----
    data class Status(val message: String, val english: Boolean?)
    private val mutableStatus = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = mutableStatus.asStateFlow()
    fun report(message: String, english: Boolean?) {
        mutableStatus.value = Status(message, english)
    }

    /** "Ask me": the question on screen, and what each answer does. */
    data class Question(val message: String, val onKeep: () -> Unit, val onTryAnother: () -> Unit)
    private val mutableQuestion = MutableStateFlow<Question?>(null)
    val question: StateFlow<Question?> = mutableQuestion.asStateFlow()
    fun ask(question: Question?) {
        mutableQuestion.value = question
    }
    fun answer(tryAnother: Boolean) {
        val q = mutableQuestion.value ?: return
        mutableQuestion.value = null
        if (tryAnother) q.onTryAnother() else q.onKeep()
    }

    /** The source last checked (so each source is checked once), and what was tried for an episode. */
    var checkedKey: String? = null
    var triedForVideo: String? = null
    val triedKeys = mutableSetOf<String>()
    var attempts = 0

    /** Why the source was picked, when the dub preference decided it. */
    var pickReason: String? = null

    // ---- Reading source names ----
    private val englishDub = Regex(
        "(eng(lish)?[ ._\\-]*dub(bed)?|dub(bed)?[ ._\\-]*eng(lish)?|\\[dub]|\\(dub\\)|\\bdubbed\\b|dual[ ._\\-]*audio|multi[ ._\\-]*audio|english[ ._\\-]*audio|🇬🇧|🇺🇸)",
        RegexOption.IGNORE_CASE,
    )
    private val anyDub = Regex("\\bdub\\b", RegexOption.IGNORE_CASE)
    private val otherDub = Regex(
        "(latino|spanish|español|castellano|french|fran[cç]ais|german|deutsch|italian|italiano|hindi|tamil|telugu|portuguese|russian|arabic|korean|chinese|turkish|polish)[ ._\\-]*(dub|audio)",
        RegexOption.IGNORE_CASE,
    )
    private val subOnly = Regex(
        "(subsplease|erai[ ._\\-]?raws|\\bvostfr\\b|\\braw\\b|\\bsub(bed|s)?[ ._\\-]*only\\b|\\[sub]|\\(sub\\)|\\bjapanese[ ._\\-]*(audio|only)\\b|\\bjpn[ ._\\-]*only\\b)",
        RegexOption.IGNORE_CASE,
    )

    private fun text(stream: StreamItem): String =
        listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints.filename).joinToString(" ")

    /** +2 labeled English dub / dual audio, +1 "dub", 0 nothing said, negative for sub-only or other dubs. */
    fun score(stream: StreamItem): Int {
        val t = text(stream)
        val english = englishDub.containsMatchIn(t)
        var score = when {
            english -> 2
            anyDub.containsMatchIn(t) && !otherDub.containsMatchIn(t) -> 1
            else -> 0
        }
        if (!english && otherDub.containsMatchIn(t)) score -= 1
        if (!english && subOnly.containsMatchIn(t)) score -= 2
        return score
    }

    /** Groups to try in order: labeled dubs, then unlabeled, then the rest. Empty when off. */
    fun tiers(streams: List<StreamItem>): List<List<StreamItem>> {
        if (!active || streams.isEmpty()) return emptyList()
        val scored = streams.map { it to score(it) }
        val dubs = scored.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
        val plain = scored.filter { it.second == 0 }.map { it.first }
        return listOf(dubs, plain).filter { it.isNotEmpty() }
    }

    fun isEnglish(track: AudioTrack): Boolean {
        val code = normalizeLanguageCode(track.language)
        if (code == "en" || code?.startsWith("en-") == true) return true
        val label = track.label.lowercase()
        return Regex("\\b(english|eng|en)\\b").containsMatchIn(label)
    }

    fun isUnknown(track: AudioTrack): Boolean {
        val raw = track.language?.trim()?.lowercase()
        return raw.isNullOrEmpty() || raw == "und" || raw == "unknown" || normalizeLanguageCode(raw) == null
    }
}
