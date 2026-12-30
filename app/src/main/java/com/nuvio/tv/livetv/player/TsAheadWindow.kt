package com.nuvio.tv.livetv.player

/**
 * The last moments of a TS stream nobody watches yet, from a point a picture can start at. Whole packets are kept, from
 * the last but one key picture on (so there is always a little more than one to begin with), and what tells a player how
 * to read them (PAT and PMT) is put in front.
 */
internal class TsAheadWindow(private val maxBytes: Int) {
    private var data = ByteArray(256 * 1024)
    private var size = 0
    private val keys = ArrayDeque<Int>()
    private val rest = ByteArray(PACKET)
    private var restSize = 0
    private var pat: ByteArray? = null
    private var pmt: ByteArray? = null
    private var pmtPid = -1

    /** There is a picture to start with. */
    val ready: Boolean get() = keys.isNotEmpty() && pat != null && pmt != null

    fun add(bytes: ByteArray, length: Int) {
        var at = 0
        while (at < length) {
            // Out of step (or not in step yet): on to the next packet's start.
            if (restSize == 0 && bytes[at] != SYNC) { at++; continue }
            val n = minOf(PACKET - restSize, length - at)
            bytes.copyInto(rest, restSize, at, at + n)
            restSize += n
            at += n
            if (restSize == PACKET) { restSize = 0; packet(rest) }
        }
    }

    /** Everything a player needs to start, the beginning of an unfinished packet included. */
    fun take(): ByteArray = checkNotNull(pat) + checkNotNull(pmt) + data.copyOfRange(keys.first(), size) + rest.copyOf(restSize)

    private fun packet(p: ByteArray) {
        val pid = ((p[1].toInt() and 0x1F) shl 8) or (p[2].toInt() and 0xFF)
        val starts = p[1].toInt() and 0x40 != 0
        val adaptation = p[3].toInt() and 0x20 != 0
        val payload = 4 + if (adaptation) 1 + (p[4].toInt() and 0xFF) else 0
        if (starts && pid == 0) { pat = p.copyOf(); pmtPid = programPid(p, payload) }
        if (starts && pid == pmtPid) pmt = p.copyOf()
        if (starts && isKeyPicture(p, payload, adaptation && p[4].toInt() != 0 && p[5].toInt() and 0x40 != 0)) {
            keys.addLast(size)
            while (keys.size > 2) keys.removeFirst()
        }
        if (keys.isEmpty()) return
        if (size - keys.first() + PACKET > maxBytes) {
            // Too much between two key pictures: from the newest one, or from the next one to come.
            if (keys.size > 1) keys.removeFirst()
            if (size - keys.first() + PACKET > maxBytes) { keys.clear(); size = 0; return }
        }
        if (size + PACKET > data.size) makeRoom()
        p.copyInto(data, size)
        size += PACKET
    }

    private fun makeRoom() {
        val from = keys.first()
        if (size - from <= data.size / 4 * 3) {
            data.copyInto(data, 0, from, size)
            size -= from
            for (i in keys.indices) keys[i] = keys[i] - from
        } else {
            data = data.copyOf(data.size * 2)
        }
    }

    /** The PMT's packet number, of the first programme in the PAT. */
    private fun programPid(p: ByteArray, payload: Int): Int {
        if (payload >= PACKET) return -1
        var at = payload + 1 + (p[payload].toInt() and 0xFF) + 8
        while (at + 4 <= PACKET) {
            val program = ((p[at].toInt() and 0xFF) shl 8) or (p[at + 1].toInt() and 0xFF)
            if (program == 0xFFFF) return -1
            if (program != 0) return ((p[at + 2].toInt() and 0x1F) shl 8) or (p[at + 3].toInt() and 0xFF)
            at += 4
        }
        return -1
    }

    /** The start of a video picture marked as one to begin at, or with the headers that come before one (H.264, HEVC, MPEG-2). */
    private fun isKeyPicture(p: ByteArray, payload: Int, marked: Boolean): Boolean {
        if (payload + 9 > PACKET || !startCode(p, payload) || p[payload + 3].toInt() and 0xF0 != 0xE0) return false
        if (marked) return true
        for (at in payload + 9..PACKET - 4) {
            if (!startCode(p, at)) continue
            val unit = p[at + 3].toInt() and 0xFF
            if (unit == 0xB3 || unit == 0x67 || unit == 0x47 || unit == 0x27 || unit == 0x40) return true
        }
        return false
    }

    private fun startCode(p: ByteArray, at: Int) = p[at].toInt() == 0 && p[at + 1].toInt() == 0 && p[at + 2].toInt() == 1

    companion object {
        const val PACKET = 188
        const val SYNC: Byte = 0x47
    }
}
