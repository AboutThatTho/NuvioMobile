package com.nuvio.tv.youtube

/** How much of a nuTube video is loaded before it starts: short, as YouTube's own apps do. */
internal object OneTubeStartupBufferPolicy {
    const val MAX_INITIAL_BUFFER_MS = 1_000
}
