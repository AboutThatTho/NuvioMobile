package com.nuvio.tv.ui.screens.detail

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * The shade between a title's picture and the words on it, from the side the words start on. It stays dark enough for
 * white words on a white picture (4.5:1) as far as the words go, then fades out: it used to fade from the start, and the
 * description's ends and the last buttons were lost on a bright picture.
 */
private val SHADE = floatArrayOf(1f, 0.95f, 0.87f, 0.78f, 0.69f, 0.63f, 0.60f, 0.24f, 0f)

/** Where each step of the shade is, as a part of [LEFT_GRADIENT_FADE_FRACTION] of the page. */
internal val TITLE_SHADE_STOPS = floatArrayOf(0f, 0.10f, 0.22f, 0.36f, 0.52f, 0.66f, 0.76f, 0.90f, 1f)

internal fun titleShade(page: Color): IntArray = IntArray(SHADE.size) { page.copy(alpha = SHADE[it]).toArgb() }
