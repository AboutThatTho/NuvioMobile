package com.nuvio.tv.livetv.record

import android.content.Context
import com.nuvio.stalker.StalkerStreamRef
import com.nuvio.tv.R
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.CatchupInfo
import com.nuvio.tv.livetv.model.LiveChannel
import java.text.Normalizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/** The channel a recording is set for, saved with it so it can start without loading Live TV. */
data class ChannelSnapshot(
    val key: String,
    val sourceId: String,
    val name: String,
    val logo: String?,
    val url: String,
    val headers: Map<String, String>,
    val catchup: CatchupInfo?,
    val stalkerRef: StalkerStreamRef? = null,
) {
    fun toChannel(): LiveChannel = LiveChannel(
        key = key, sourceId = sourceId, sourceName = "", name = name, tvgId = null, tvgName = null,
        logo = logo, groupId = "", group = "", number = 0, url = url, headers = headers, catchup = catchup, stalkerRef = stalkerRef
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key); put("sourceId", sourceId); put("name", name); put("logo", logo ?: "")
        put("url", url); put("headers", JSONObject(headers as Map<*, *>))
        stalkerRef?.let { put("stalkerRef", it.encode()) }
        catchup?.let { c ->
            put("catchup", JSONObject().apply {
                put("type", c.type); put("source", c.source ?: ""); put("days", c.days); put("correction", c.correctionHours)
            })
        }
    }

    companion object {
        // Recordings belong to the original channel, whichever spot they were set from.
        fun of(c: LiveChannel) = ChannelSnapshot(com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(c.key), c.sourceId, c.name, c.logo,
            if (c.stalkerRef != null) "" else c.url, if (c.stalkerRef != null) emptyMap() else c.headers, c.catchup, c.stalkerRef)

        fun fromJson(o: JSONObject): ChannelSnapshot {
            val h = o.optJSONObject("headers")
            val headers = HashMap<String, String>()
            h?.keys()?.forEach { k -> headers[k] = h.optString(k) }
            val c = o.optJSONObject("catchup")?.let {
                CatchupInfo(it.optString("type"), it.optString("source").ifBlank { null }, it.optInt("days"), it.optDouble("correction", 0.0))
            }
            return ChannelSnapshot(
                o.optString("key"), o.optString("sourceId"), o.optString("name"), o.optString("logo").ifBlank { null },
                o.optString("url"), headers, c, StalkerStreamRef.decode(o.optString("stalkerRef"))
            )
        }
    }
}

/** A show set to record. */
data class RecordingSchedule(
    val id: String,
    val channel: ChannelSnapshot,
    val title: String,
    val episode: String?,
    val description: String?,
    val startMs: Long,
    val stopMs: Long,
    /** Downloaded from the provider's catch-up after it ends (the reliable way), not recorded live. */
    val useCatchup: Boolean,
    /** Set by a series rule (its id), or null for a single show. */
    val seriesId: String? = null,
    val attempts: Int = 0,
    /** Next time to try (catch-up downloads retry a few times). */
    val nextTryMs: Long = 0L,
    /** Extra time before and after, from the settings when it was set (-1: the old 2 and 5 min). */
    val preMs: Long = -1L,
    val postMs: Long = -1L,
    val providerProgramId: String? = null,
    val providerSourceIdentity: String? = null,
    /** The guide marked it as new (null: not known, set before this was saved). */
    val isNew: Boolean? = null,
    /** Stored listing time, before the user's display offset. Used if its synopsis arrives later. */
    val guideStartMs: Long? = null,
    /** Channels this airing's catch-up already failed on (the series' channel, then backups tried). */
    val tried: List<String> = emptyList(),
) {
    val pre: Long get() = if (preMs >= 0) preMs else LiveTvRecordingScheduler.PRE_MS
    val post: Long get() = if (postMs >= 0) postMs else LiveTvRecordingScheduler.POST_MS

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("channel", channel.toJson()); put("title", title)
        put("episode", episode ?: ""); put("description", description ?: "")
        put("startMs", startMs); put("stopMs", stopMs); put("useCatchup", useCatchup)
        put("seriesId", seriesId ?: ""); put("attempts", attempts); put("nextTryMs", nextTryMs)
        put("preMs", preMs); put("postMs", postMs)
        providerProgramId?.let { put("providerProgramId", it) }
        providerSourceIdentity?.let { put("providerSourceIdentity", it) }
        isNew?.let { put("isNew", it) }
        guideStartMs?.let { put("guideStartMs", it) }
        if (tried.isNotEmpty()) put("tried", JSONArray(tried))
    }

    companion object {
        fun fromJson(o: JSONObject) = RecordingSchedule(
            id = o.optString("id"),
            channel = ChannelSnapshot.fromJson(o.getJSONObject("channel")),
            title = o.optString("title"),
            episode = o.optString("episode").ifBlank { null },
            description = o.optString("description").ifBlank { null },
            startMs = o.optLong("startMs"),
            stopMs = o.optLong("stopMs"),
            useCatchup = o.optBoolean("useCatchup"),
            seriesId = o.optString("seriesId").ifBlank { null },
            attempts = o.optInt("attempts"),
            nextTryMs = o.optLong("nextTryMs"),
            preMs = o.optLong("preMs", -1L),
            postMs = o.optLong("postMs", -1L),
            providerProgramId = o.optString("providerProgramId").ifBlank { null },
            providerSourceIdentity = o.optString("providerSourceIdentity").ifBlank { null },
            isNew = if (o.has("isNew")) o.optBoolean("isNew") else null,
            guideStartMs = o.optLong("guideStartMs").takeIf { it > 0 },
            tried = o.optJSONArray("tried")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
        )
    }
}

/** A copy of a series' channel in another playlist (Backup Channels). */
data class SeriesBackupCopy(
    val channel: LiveChannel,
    val playlistName: String,
    val catchupDays: Int,
    /** Has catch-up, so it can be used. */
    val usable: Boolean,
    /** Unticked in Backup Channels. */
    val skipped: Boolean,
)

/** A recording rule for one channel, matching a series title or a keyword phrase. */
data class SeriesRule(
    val id: String,
    val channel: ChannelSnapshot,
    val title: String,
    /** Keep only the newest this many episodes (0 = keep them all). */
    val keepLast: Int = 0,
    /**
     * Episodes this series has recorded (see [LiveTvRecordingScheduler.episodeKey]), kept even
     * after a recording is deleted or dropped by "keep the last N", so a repeat later in the
     * week is never recorded again.
     */
    val seen: List<String> = emptyList(),
    /** Only airings the guide marks as new ("NEW", "(New)", or the guide's own new tag). */
    val newOnly: Boolean = false,
    /** This series' own extra time before / after each episode, in minutes (-1 = the Recordings setting). */
    val preMin: Int = -1,
    val postMin: Int = -1,
    val matchKeyword: Boolean = false,
    /** Guide start times of individual keyword airings canceled by hand. */
    val skippedStarts: List<Long> = emptyList(),
    /** Backup channels turned off for this series (catch-up isn't tried from other playlists). */
    val backupsOff: Boolean = false,
    /** Copies in other playlists (channel keys) unticked in Backup Channels. */
    val backupSkip: List<String> = emptyList()
) {
    val norm: String get() = LiveTvRepository.normalize(title)
    val hasOwnTimes: Boolean get() = preMin >= 0 || postMin >= 0
    internal val keyword = if (matchKeyword) {
        normalizeRecordingKeyword(title).takeIf { it.any(Char::isLetterOrDigit) }.orEmpty()
    } else ""

    internal fun matchesKeyword(programTitle: String): Boolean =
        keyword.isNotEmpty() && normalizeRecordingKeyword(programTitle).contains(keyword)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("channel", channel.toJson()); put("title", title); put("keepLast", keepLast)
        put("seen", org.json.JSONArray(seen)); put("newOnly", newOnly)
        put("preMin", preMin); put("postMin", postMin)
        if (matchKeyword) put("matchKeyword", true)
        if (skippedStarts.isNotEmpty()) put("skippedStarts", JSONArray(skippedStarts))
        if (backupsOff) put("backupsOff", true)
        if (backupSkip.isNotEmpty()) put("backupSkip", JSONArray(backupSkip))
    }

    companion object {
        fun fromJson(o: JSONObject) = SeriesRule(
            o.optString("id"), ChannelSnapshot.fromJson(o.getJSONObject("channel")), o.optString("title"), o.optInt("keepLast"),
            o.optJSONArray("seen")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
            o.optBoolean("newOnly", false),
            o.optInt("preMin", -1),
            o.optInt("postMin", -1),
            o.optBoolean("matchKeyword"),
            o.optJSONArray("skippedStarts")?.let { a -> (0 until a.length()).map { a.optLong(it) }.filter { it > 0L } }.orEmpty(),
            o.optBoolean("backupsOff"),
            o.optJSONArray("backupSkip")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
        )
    }
}

enum class KeywordRecordingResult { ADDED, ALREADY_EXISTS, INVALID }

private val keywordWhitespace = Regex("""[\p{Z}\s]+""")

/** A recording keyword with its spaces tidied. */
internal fun recordingKeywordPhrase(text: String): String = keywordWhitespace.replace(text, " ").trim()

private fun normalizeRecordingKeyword(text: String): String =
    Normalizer.normalize(recordingKeywordPhrase(text), Normalizer.Form.NFC).lowercase()

/**
 * A recording set by hand that repeats: the same time on the chosen days of the week
 * ([days] as Calendar.SUNDAY..SATURDAY). The next week's airings are set ahead of time.
 */
data class RepeatRule(
    val id: String,
    val channel: ChannelSnapshot,
    val title: String,
    /** Start, in minutes after midnight (local time). */
    val minuteOfDay: Int,
    val lengthMin: Int,
    val days: Set<Int>,
    /** Airings cancelled by hand (their start times), so they aren't set again. */
    val skipped: List<Long> = emptyList()
) {
    /** A repeat uses a named set of days or a custom list. */
    enum class DaysKind { EVERY_DAY, WEEKDAYS, WEEKENDS, LIST }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("channel", channel.toJson()); put("title", title)
        put("minuteOfDay", minuteOfDay); put("lengthMin", lengthMin)
        put("days", JSONArray(days.sorted())); put("skipped", JSONArray(skipped))
    }

    companion object {
        fun fromJson(o: JSONObject) = RepeatRule(
            o.optString("id"), ChannelSnapshot.fromJson(o.getJSONObject("channel")), o.optString("title"),
            o.optInt("minuteOfDay"), o.optInt("lengthMin", 60).coerceAtLeast(1),
            o.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) }.filter { it in 1..7 }.toSet() }.orEmpty(),
            o.optJSONArray("skipped")?.let { a -> (0 until a.length()).map { a.optLong(it) } }.orEmpty()
        )

        /** The shape of [days], compared by day set — never by the translated label. */
        fun daysKind(days: Set<Int>): DaysKind {
            val weekdays = setOf(2, 3, 4, 5, 6)
            return when {
                days.size == 7 -> DaysKind.EVERY_DAY
                days == weekdays -> DaysKind.WEEKDAYS
                days == setOf(1, 7) -> DaysKind.WEEKENDS
                else -> DaysKind.LIST
            }
        }

        /** "Every day", "Weekdays", "Weekends" or "Mon, Wed, Fri", in the device's language. */
        fun daysLabel(context: Context, days: Set<Int>): String {
            return when (daysKind(days)) {
                DaysKind.EVERY_DAY -> context.getString(R.string.iptv_manual_recording_repeat_every_day)
                DaysKind.WEEKDAYS -> context.getString(R.string.iptv_manual_recording_repeat_weekdays)
                DaysKind.WEEKENDS -> context.getString(R.string.iptv_manual_recording_repeat_weekends)
                DaysKind.LIST -> {
                    val names = java.text.DateFormatSymbols.getInstance().shortWeekdays
                    // Monday first, Sunday last.
                    listOf(2, 3, 4, 5, 6, 7, 1).filter { it in days }.joinToString(", ") { names[it] }
                }
            }
        }
    }
}
