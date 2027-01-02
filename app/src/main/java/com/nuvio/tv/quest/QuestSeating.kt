package com.nuvio.tv.quest

/**
 * Who of the party sits where. A seat is a number of the place's own; what number means what is up to [QuestParty].
 * Nobody moves because somebody else came: whoever sits, stays.
 */
object QuestSeating {
    /**
     * @param people everybody to seat, in the order they came
     * @param now where they sit
     * @param before where those who were here earlier sat
     * @param told the seats that friends in VR took themselves
     * @param own the viewer's seat
     * @param stays whether somebody in this seat may keep it, now that the viewer sits where they sit
     * @param free the best seat that isn't taken; null: the place is full
     * @return the seats; who isn't in it found none
     */
    fun seat(people: List<String>, now: Map<String, Int>, before: Map<String, Int>, told: Map<String, Int>, own: Int, stays: (Int) -> Boolean, free: (Set<Int>) -> Int?): Map<String, Int> {
        val taken = hashSetOf(own)
        val seats = LinkedHashMap<String, Int>()
        fun give(who: String, seat: Int): Boolean = taken.add(seat).also { if (it) seats[who] = seat }
        people.forEach { who -> now[who]?.let { if (told[who] == it || (told[who] == null && stays(it))) give(who, it) } }
        // Somebody in VR went to another seat: theirs if nobody has it, otherwise they are shown where they were.
        people.forEach { who -> if (who !in seats) told[who]?.let { give(who, it) } }
        people.forEach { who -> if (who !in seats) now[who]?.let { if (stays(it)) give(who, it) } }
        people.forEach { who -> if (who !in seats) before[who]?.let { if (stays(it)) give(who, it) } }
        people.forEach { who -> if (who !in seats) free(taken)?.let { give(who, it) } }
        return seats
    }
}
