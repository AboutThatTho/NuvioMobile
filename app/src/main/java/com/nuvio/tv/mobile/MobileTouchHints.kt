package com.nuvio.tv.mobile

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R

/**
 * Hints written for a remote ("OK: game info", "Hold OK on a show") read wrong on a phone. These
 * pick the phone's wording; a TV (the launcher) is unchanged.
 */

/** [touch] (the same hint worded for taps: "Tap", "Press and hold") on a phone, else [tv]. */
@StringRes
fun touchHint(@StringRes tv: Int, @StringRes touch: Int): Int = if (MobileMode.phoneDevice || MobileMode.scaffoldShown) touch else tv

/** False on a phone: a hint that only explains remote keys (◀ ▶, Back) is left out there. */
val keyHintsShown: Boolean get() = !MobileMode.phoneDevice && !MobileMode.scaffoldShown

private val SENTENCE_END = Regex("(?<=[.!?।])\\s+|(?<=[。！？])")

/** A description that says what something is, then which remote keys to press: on a phone only the first sentence. */
fun touchDescription(text: String): String = if (keyHintsShown) text else firstSentence(text)

internal fun firstSentence(text: String): String = text.split(SENTENCE_END, limit = 2).first().trim()

/** [text] without its first sentence, which a phone words differently. */
internal fun afterFirstSentence(text: String): String = text.split(SENTENCE_END, limit = 2).getOrElse(1) { "" }.trim()

/** What Settings calls the page that arranges the menu: Menu Bar where the pages are in a bar at the bottom, else Sidebar. */
@Composable
@StringRes
fun menuSettingsName(): Int = if (rememberIsMobileView()) R.string.phone_menu_bar else R.string.iptv_side_menu_menu_features

/** A text that points to "Settings › Sidebar", with the name that page has now ([menuSettingsName]). */
@Composable
fun menuSettingsPath(@StringRes text: Int): String =
    stringResource(text).replace(stringResource(R.string.iptv_side_menu_menu_features), stringResource(menuSettingsName()))
