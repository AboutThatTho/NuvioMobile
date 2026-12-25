package com.nuvio.tv.livetv.lists

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** The category the built-in Nuvio channels are shown in. */
const val NUVIO_CHANNELS_GROUP = "Nuvio Channels"

/**
 * Nuvio Launcher Thor's own 24/7 channels (from Nuvio TV Thor's stations): list channels that come built in, each
 * with a fixed lineup of titles and its own channel number. They are scheduled and played by [ListChannels] like a
 * channel made from a list (same guide, same player, joining the programme on now part-way), but are never saved,
 * synced or edited: the lineups live here. Titles are found on Cinemeta by IMDb id, or by name and year (the answer
 * is remembered on the TV).
 */
object NuvioChannels {
    /** A show or film on a channel: found by its IMDb id, or on Cinemeta by name and year. */
    data class Pick(val title: String, val year: Int? = null, val imdb: String? = null)

    private class Def(val id: String, val name: String, val number: Int, val type: String, val picks: List<Pick>, val ordered: Boolean)

    private fun series(id: String, name: String, number: Int, pick: Pick) = Def(id, name, number, "series", listOf(pick), ordered = true)

    private val defs = listOf(
        series("dbz247", "DBZ 24/7", 900, Pick("Dragon Ball Z", 1989, "tt0214341")),
        Def(
            "toonami", "Toonami", 901, "series",
            listOf(
                Pick("Dragon Ball Z", 1989, "tt0214341"), Pick("Sailor Moon", 1992), Pick("Mobile Suit Gundam Wing", 1995),
                Pick("Outlaw Star", 1998), Pick("Cowboy Bebop", 1998), Pick("Yu Yu Hakusho", 1992), Pick("Rurouni Kenshin", 1996),
                Pick("The Big O", 1999), Pick("Tenchi Universe", 1995), Pick("Zoids: Chaotic Century", 1999), Pick("Dragon Ball GT", 1996),
                Pick("Inuyasha", 2000), Pick("Naruto", 2002), Pick("Fullmetal Alchemist", 2003), Pick("Bleach", 2004),
            ),
            ordered = true,
        ),
        series("dbgt", "Dragon Ball GT 24/7", 902, Pick("Dragon Ball GT", 1996)),
        series("daima", "Dragon Ball Daima 24/7", 903, Pick("Dragon Ball Daima", 2024)),
        series("dbsuper", "Dragon Ball Super 24/7", 904, Pick("Dragon Ball Super", 2015)),
        Def(
            "dbmovies", "Dragon Ball Movies", 905, "movie",
            listOf(
                Pick("Dragon Ball: Curse of the Blood Rubies", 1986), Pick("Dragon Ball: Sleeping Princess in Devil's Castle", 1987),
                Pick("Dragon Ball: Mystical Adventure", 1988), Pick("Dragon Ball Z: Dead Zone", 1989), Pick("Dragon Ball Z: The World's Strongest", 1990),
                Pick("Dragon Ball Z: The Tree of Might", 1990), Pick("Dragon Ball Z: Bardock - The Father of Goku", 1990), Pick("Dragon Ball Z: Lord Slug", 1991),
                Pick("Dragon Ball Z: Cooler's Revenge", 1991), Pick("Dragon Ball Z: The Return of Cooler", 1992), Pick("Dragon Ball Z: Super Android 13!", 1992),
                Pick("Dragon Ball Z: Broly - The Legendary Super Saiyan", 1993), Pick("Dragon Ball Z: The History of Trunks", 1993), Pick("Dragon Ball Z: Bojack Unbound", 1993),
                Pick("Dragon Ball Z: Broly - Second Coming", 1994), Pick("Dragon Ball Z: Bio-Broly", 1994), Pick("Dragon Ball Z: Fusion Reborn", 1995),
                Pick("Dragon Ball Z: Wrath of the Dragon", 1995), Pick("Dragon Ball: The Path to Power", 1996), Pick("Dragon Ball Z: Battle of Gods", 2013),
                Pick("Dragon Ball Z: Resurrection 'F'", 2015), Pick("Dragon Ball Super: Broly", 2018), Pick("Dragon Ball Super: Super Hero", 2022),
            ),
            ordered = true,
        ),
        series("mha", "My Hero Academia 24/7", 910, Pick("My Hero Academia", 2016, "tt5626028")),
        series("demonslayer", "Demon Slayer 24/7", 911, Pick("Demon Slayer: Kimetsu no Yaiba", 2019, "tt9335498")),
        Def(
            "ghibli", "Studio Ghibli", 920, "movie",
            listOf(
                Pick("Nausicaä of the Valley of the Wind", 1984), Pick("Castle in the Sky", 1986), Pick("My Neighbor Totoro", 1988), Pick("Grave of the Fireflies", 1988),
                Pick("Kiki's Delivery Service", 1989), Pick("Only Yesterday", 1991), Pick("Porco Rosso", 1992), Pick("Ocean Waves", 1993), Pick("Pom Poko", 1994),
                Pick("Whisper of the Heart", 1995), Pick("Princess Mononoke", 1997), Pick("My Neighbors the Yamadas", 1999), Pick("Spirited Away", 2001),
                Pick("The Cat Returns", 2002), Pick("Howl's Moving Castle", 2004), Pick("Tales from Earthsea", 2006), Pick("Ponyo", 2008),
                Pick("The Secret World of Arrietty", 2010), Pick("From Up on Poppy Hill", 2011), Pick("The Wind Rises", 2013),
                Pick("The Tale of the Princess Kaguya", 2013), Pick("When Marnie Was There", 2014), Pick("Earwig and the Witch", 2020), Pick("The Boy and the Heron", 2023),
            ),
            ordered = false,
        ),
        Def(
            "marvel", "Marvel Movies", 930, "movie",
            listOf(
                Pick("Iron Man", 2008), Pick("The Incredible Hulk", 2008), Pick("Iron Man 2", 2010), Pick("Thor", 2011), Pick("Captain America: The First Avenger", 2011),
                Pick("The Avengers", 2012), Pick("Iron Man 3", 2013), Pick("Thor: The Dark World", 2013), Pick("Captain America: The Winter Soldier", 2014),
                Pick("Guardians of the Galaxy", 2014), Pick("Avengers: Age of Ultron", 2015), Pick("Ant-Man", 2015), Pick("Captain America: Civil War", 2016),
                Pick("Doctor Strange", 2016), Pick("Guardians of the Galaxy Vol. 2", 2017), Pick("Spider-Man: Homecoming", 2017), Pick("Thor: Ragnarok", 2017),
                Pick("Black Panther", 2018), Pick("Avengers: Infinity War", 2018), Pick("Ant-Man and the Wasp", 2018), Pick("Captain Marvel", 2019),
                Pick("Avengers: Endgame", 2019), Pick("Spider-Man: Far From Home", 2019), Pick("Black Widow", 2021), Pick("Shang-Chi and the Legend of the Ten Rings", 2021),
                Pick("Eternals", 2021), Pick("Spider-Man: No Way Home", 2021), Pick("Doctor Strange in the Multiverse of Madness", 2022), Pick("Thor: Love and Thunder", 2022),
                Pick("Black Panther: Wakanda Forever", 2022), Pick("Ant-Man and the Wasp: Quantumania", 2023), Pick("Guardians of the Galaxy Vol. 3", 2023),
                Pick("The Marvels", 2023), Pick("Deadpool & Wolverine", 2024), Pick("Captain America: Brave New World", 2025), Pick("Thunderbolts*", 2025),
                Pick("The Fantastic Four: First Steps", 2025),
            ),
            ordered = true,
        ),
        series("lucy", "I Love Lucy", 940, Pick("I Love Lucy", 1951, "tt0043208")),
        series("twilightzone", "The Twilight Zone", 941, Pick("The Twilight Zone", 1959)),
        series("unsolved", "Unsolved Mysteries", 950, Pick("Unsolved Mysteries", 1987)),
        Def(
            "kungfu", "Kung Fu Cinema", 960, "movie",
            listOf(
                Pick("Come Drink with Me", 1966), Pick("The One-Armed Swordsman", 1967), Pick("Fist of Fury", 1972), Pick("The Way of the Dragon", 1972),
                Pick("Enter the Dragon", 1973), Pick("The 36th Chamber of Shaolin", 1978), Pick("Five Deadly Venoms", 1978), Pick("Drunken Master", 1978),
                Pick("Snake in the Eagle's Shadow", 1978), Pick("Project A", 1983), Pick("Police Story", 1985), Pick("Once Upon a Time in China", 1991),
                Pick("Iron Monkey", 1993), Pick("Fist of Legend", 1994), Pick("The Legend of Drunken Master", 1994), Pick("Crouching Tiger, Hidden Dragon", 2000),
                Pick("Hero", 2002), Pick("Kung Fu Hustle", 2004), Pick("Ip Man", 2008), Pick("The Raid", 2011),
            ),
            ordered = false,
        ),
    )

    private const val ID_PREFIX = "nuvio-"

    /** The built-in channels, as list channels (fixed seeds, so every TV has the same lineup order). */
    val all: List<ListChannel> = defs.map { d ->
        ListChannel(
            id = ID_PREFIX + d.id,
            name = d.name,
            refs = listOf(ListRef.Titles(d.id, d.name, d.type, d.picks)),
            seed = d.id.hashCode().toLong(),
            ordered = d.ordered,
        )
    }

    private val numbers: Map<String, Int> = defs.associate { (ID_PREFIX + it.id) to it.number }

    fun isBuiltIn(id: String): Boolean = id.startsWith(ID_PREFIX) && id in numbers
    fun numberOf(id: String): Int? = numbers[id]

    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }
    private var prefs: SharedPreferences? = null

    internal fun init(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences("nuvio_channels", Context.MODE_PRIVATE)
    }

    /** A Titles list's items: each pick found on Cinemeta, in the lineup's order. Picks that can't be found are left out. */
    internal suspend fun items(ref: ListRef.Titles): List<ListItem> = withContext(Dispatchers.IO) {
        ref.picks.mapNotNull { pick ->
            runCatching { idFor(pick, ref.type) }.getOrNull()?.let { id ->
                ListItem(id, ref.type, pick.title, "https://images.metahub.space/poster/medium/$id/img", null)
            }
        }
    }

    private fun norm(t: String) = t.lowercase().replace("&", "and").filter { it.isLetterOrDigit() }

    private fun idFor(pick: Pick, type: String): String? {
        pick.imdb?.let { return it }
        val key = "id.$type.${norm(pick.title)}.${pick.year}"
        prefs?.getString(key, null)?.let { return it }
        val q = URLEncoder.encode(pick.title, "UTF-8").replace("+", "%20")
        val metas = http.newCall(Request.Builder().url("https://v3-cinemeta.strem.io/catalog/$type/top/search=$q.json").build()).execute().use { r ->
            if (!r.isSuccessful) return null
            JSONObject(r.body?.string().orEmpty()).optJSONArray("metas")
        } ?: return null
        val list = (0 until metas.length()).mapNotNull { metas.optJSONObject(it) }
        fun yearOf(o: JSONObject) = Regex("""\d{4}""").find(o.optString("releaseInfo").ifBlank { o.optString("year") })?.value?.toIntOrNull()
        fun yearOk(o: JSONObject) = pick.year == null || yearOf(o)?.let { kotlin.math.abs(it - pick.year) <= 1 } == true
        val want = norm(pick.title)
        val best = list.firstOrNull { norm(it.optString("name")) == want && yearOk(it) }
            ?: list.firstOrNull { norm(it.optString("name")) == want }
            ?: list.firstOrNull { yearOk(it) && (norm(it.optString("name")).contains(want) || want.contains(norm(it.optString("name")))) }
        val id = best?.optString("id")?.takeIf { it.startsWith("tt") } ?: return null
        prefs?.edit()?.putString(key, id)?.apply()
        return id
    }
}
