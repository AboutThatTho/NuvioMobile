package com.nuvio.tv.core.party

/**
 * Nuvio Thor: the party's theater looks ("skin,hair,hair colour,shirt,eyes"), by member id, as they arrive on the
 * party's channel. Kept apart from the network so its rules can be tested:
 * - a look may arrive before the roster that lists its sender: it's held (up to [PENDING_MS]) and shows once they're listed;
 * - an older revision of someone's look never replaces a newer one (their Thor numbers each change);
 * - someone who leaves is forgotten; a rejoin under a new member id is someone new.
 */
internal class PartyLooks(private val now: () -> Long = System::currentTimeMillis) {
    private data class Entry(val look: String, val revision: Long, val at: Long)

    private val entries = mutableMapOf<String, Entry>()
    private var roster: Set<String>? = null

    /** A look from [memberId]; false when it changes nothing (bad format, or older than the one held). */
    @Synchronized
    fun receive(memberId: String, look: String, revision: Long): Boolean {
        if (!LOOK.matches(look)) return false
        val old = entries[memberId]
        if (old != null && revision < old.revision) return false
        if (old == null && entries.size >= MAX) return false
        entries[memberId] = Entry(look, revision, now())
        return old?.look != look || roster?.contains(memberId) == true
    }

    /** The party's members now: looks of those who left go; looks not yet matched to anyone wait a little longer. */
    @Synchronized
    fun roster(members: Set<String>) {
        roster = members
        val t = now()
        entries.entries.removeAll { (id, e) -> id !in members && t - e.at > PENDING_MS }
    }

    @Synchronized
    fun left(memberId: String) {
        entries.remove(memberId)
        roster = roster?.minus(memberId)
    }

    /** What the theater shows: looks of members on the roster. */
    @Synchronized
    fun visible(): Map<String, String> {
        val members = roster ?: return emptyMap()
        return entries.filterKeys { it in members }.mapValues { it.value.look }
    }

    /** Members (other than [self]) whose look hasn't come yet. */
    @Synchronized
    fun missing(self: String?): Set<String> = (roster ?: emptySet()) - entries.keys - setOfNotNull(self)

    @Synchronized
    fun clear() {
        entries.clear()
        roster = null
    }

    companion object {
        val LOOK = Regex("^\\d{1,2}(,\\d{1,2}){4}$")
        const val PENDING_MS = 30_000L
        private const val MAX = 64
    }
}
