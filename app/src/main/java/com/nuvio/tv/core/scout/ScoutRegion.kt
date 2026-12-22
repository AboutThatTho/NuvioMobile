package com.nuvio.tv.core.scout

import java.util.Locale

/** The box's own region from Android's system settings, never Nuvio's chosen language; two letters or nothing. */
internal fun scoutBoxRegion(system: Locale?): String? =
    system?.country?.uppercase(Locale.ROOT)?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }

internal fun scoutBoxRegion(): String? =
    scoutBoxRegion(runCatching { android.content.res.Resources.getSystem().configuration.locales[0] }.getOrNull())

/** Where the viewer lives: the box's region, or the app language's country when the box has none. */
internal fun scoutRegion(box: String?, app: Locale): String = box ?: app.country

internal fun scoutRegion(): String = scoutRegion(scoutBoxRegion(), Locale.getDefault())

/** A region's name in the app's language. */
internal fun scoutRegionName(country: String, app: Locale): String =
    Locale("", country).getDisplayCountry(app).ifBlank { country }

/** A title's rating in the viewer's country, else the US one. */
internal fun scoutCertification(country: String, ratingIn: (String) -> String?): String? =
    ratingIn(country.uppercase(Locale.ROOT)) ?: ratingIn("US")

/** The countries the country page can show: the ones TMDB has streaming listings for. */
private val SCOUT_COUNTRIES = (
    "AE AR AT AU BE BG BR CA CH CL CO CR CZ DE DK EC EE EG ES FI FR GB GR GT HK HR HU ID IE IL IN IS IT JP KE KR LT LV " +
        "MX MY NG NL NO NZ PE PH PK PL PT RO RS SA SE SG SI SK TH TR TW UA US UY VE VN ZA"
    ).split(" ")

/** The countries to choose from by name in the app's language, with the box's own first. */
internal fun scoutCountryChoices(box: String?, app: Locale): List<String> {
    val byName = compareBy<String, String>(java.text.Collator.getInstance(app)) { scoutRegionName(it, app) }
    return listOfNotNull(box) + (SCOUT_COUNTRIES - setOfNotNull(box)).sortedWith(byName)
}
