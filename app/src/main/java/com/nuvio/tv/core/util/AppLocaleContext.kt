package com.nuvio.tv.core.util

import android.content.Context
import android.content.res.Configuration
import com.nuvio.tv.LocaleCache
import java.util.Locale

/**
 * Resolves this context against the app's own language setting.
 *
 * An injected `@ApplicationContext` keeps the system configuration, so it returns the wrong
 * language whenever the app language differs from the device's. Returns the receiver unchanged
 * when no app language is set.
 *
 * Only the language is set. A copy of the whole configuration would also hold on to the screen as it is now: an
 * activity on a phone then stays upright in its own eyes after the phone turned for a video.
 */
fun Context.withAppLocale(): Context {
    val tag = LocaleCache.localeTag.takeIf { it != LocaleCache.UNSET && it.isNotEmpty() }
        ?: return this
    val locale = Locale.forLanguageTag(tag)
    if (locale.toLanguageTag().isEmpty()) return this
    return localizedContext(languageOnly(locale))
}

/** Dates and numbers in the app's own language too. Android puts the system's back when a screen turns, so not only at the start. */
fun useAppLocaleForFormats() {
    val tag = LocaleCache.localeTag.takeIf { it != LocaleCache.UNSET && it.isNotEmpty() } ?: return
    Locale.setDefault(Locale.forLanguageTag(tag))
}

/** [locale] and nothing else: what isn't set keeps following the system. */
internal fun languageOnly(locale: Locale): Configuration = Configuration().apply {
    fontScale = 0f // Not set: 1 would undo the font size chosen in Android
    setLocale(locale)
}
