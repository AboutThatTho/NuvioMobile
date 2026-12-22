package com.nuvio.tv.music

import com.nuvio.tv.ui.theme.NuvioPrimitives

/** Music's fixed white and black, named for what they're for. */
internal object MusicLook {
    /** Text and icons on artwork, video and coloured buttons; glass fills and hairlines with a low alpha. */
    val OnImage = NuvioPrimitives.white
    /** A focused button, as Nuvio's own: white, with dark text. */
    val Focus = NuvioPrimitives.white
    /** Shades over artwork and video, and the black behind a video. */
    val Shade = NuvioPrimitives.black
    /** The record behind the artwork, and the hole in its middle. */
    val Vinyl = NuvioPrimitives.neutral950
    /** A QR code's background: phones read it best on plain white. */
    val QrPaper = NuvioPrimitives.white
}
