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
        // Added Dec 25: the blocks rotate show by show; the movie channels play in order unless shuffled.
        series("dawsons", "Dawson's Creek 24/7", 970, Pick("Dawson's Creek", 1998)),
        Def(
            "nick", "Classic Nickelodeon", 971, "series",
            listOf(Pick("Rugrats", 1991), Pick("Doug", 1991), Pick("The Ren & Stimpy Show", 1991), Pick("Rocko's Modern Life", 1993), Pick("Aaahh!!! Real Monsters", 1994), Pick("Hey Arnold!", 1996), Pick("The Angry Beavers", 1997), Pick("CatDog", 1998), Pick("The Wild Thornberrys", 1998), Pick("SpongeBob SquarePants", 1999), Pick("Invader Zim", 2001), Pick("The Fairly OddParents", 2001), Pick("Danny Phantom", 2004), Pick("Avatar: The Last Airbender", 2005)),
            ordered = true,
        ),
        Def(
            "snick", "SNICK", 972, "series",
            listOf(Pick("All That", 1994), Pick("Kenan & Kel", 1996), Pick("Are You Afraid of the Dark?", 1990), Pick("Clarissa Explains It All", 1991), Pick("The Adventures of Pete & Pete", 1993), Pick("Salute Your Shorts", 1991), Pick("The Secret World of Alex Mack", 1994), Pick("Drake & Josh", 2004)),
            ordered = true,
        ),
        Def(
            "cartoonnetwork", "Classic Cartoon Network", 973, "series",
            listOf(Pick("Dexter's Laboratory", 1996), Pick("Johnny Bravo", 1997), Pick("Cow and Chicken", 1997), Pick("The Powerpuff Girls", 1998), Pick("Ed, Edd n Eddy", 1999), Pick("Courage the Cowardly Dog", 1999), Pick("I Am Weasel", 1997), Pick("Samurai Jack", 2001), Pick("The Grim Adventures of Billy & Mandy", 2001), Pick("Codename: Kids Next Door", 2002), Pick("Teen Titans", 2003), Pick("Foster's Home for Imaginary Friends", 2004)),
            ordered = true,
        ),
        Def(
            "tgif", "TGIF", 974, "series",
            listOf(Pick("Full House", 1987), Pick("Family Matters", 1989), Pick("Step by Step", 1991), Pick("Boy Meets World", 1993), Pick("Perfect Strangers", 1986), Pick("Hangin' with Mr. Cooper", 1992), Pick("Dinosaurs", 1991), Pick("Sabrina the Teenage Witch", 1996)),
            ordered = true,
        ),
        Def(
            "saturday", "Saturday Morning Cartoons", 975, "series",
            listOf(Pick("X-Men: The Animated Series", 1992), Pick("Spider-Man: The Animated Series", 1994), Pick("Teenage Mutant Ninja Turtles", 1987), Pick("Batman: The Animated Series", 1992), Pick("Mighty Morphin Power Rangers", 1993), Pick("Captain Planet and the Planeteers", 1990), Pick("Garfield and Friends", 1988), Pick("DuckTales", 1987), Pick("Darkwing Duck", 1991), Pick("Animaniacs", 1993), Pick("Gargoyles", 1994), Pick("Saved by the Bell", 1989)),
            ordered = true,
        ),
        Def(
            "anime90s", "90's Anime", 976, "series",
            listOf(Pick("Neon Genesis Evangelion", 1995), Pick("Cowboy Bebop", 1998), Pick("Trigun", 1998), Pick("Yu Yu Hakusho", 1992), Pick("Rurouni Kenshin", 1996), Pick("Outlaw Star", 1998), Pick("Sailor Moon", 1992), Pick("Slam Dunk", 1993), Pick("Great Teacher Onizuka", 1999), Pick("Hunter x Hunter", 1999), Pick("Berserk", 1997), Pick("Serial Experiments Lain", 1998), Pick("Mobile Suit Gundam Wing", 1995), Pick("Ranma ½", 1989), Pick("Digimon Adventure", 1999)),
            ordered = true,
        ),
        Def(
            "adultswim", "Adult Swim Classics", 977, "series",
            listOf(Pick("Space Ghost Coast to Coast", 1994), Pick("Aqua Teen Hunger Force", 2000), Pick("Harvey Birdman, Attorney at Law", 2000), Pick("Sealab 2021", 2000), Pick("The Venture Bros.", 2003), Pick("The Boondocks", 2005), Pick("Robot Chicken", 2005), Pick("Metalocalypse", 2006)),
            ordered = true,
        ),
        Def(
            "blacksitcoms", "Classic Black Sitcoms", 978, "series",
            listOf(Pick("Martin", 1992), Pick("The Fresh Prince of Bel-Air", 1990), Pick("Living Single", 1993), Pick("A Different World", 1987), Pick("Moesha", 1996), Pick("The Wayans Bros.", 1995), Pick("Sister, Sister", 1994), Pick("The Jamie Foxx Show", 1996), Pick("The Bernie Mac Show", 2001), Pick("Everybody Hates Chris", 2005)),
            ordered = true,
        ),
        series("martin", "Martin 24/7", 979, Pick("Martin", 1992)),
        series("freshprince", "Fresh Prince 24/7", 980, Pick("The Fresh Prince of Bel-Air", 1990)),
        series("seinfeld", "Seinfeld 24/7", 981, Pick("Seinfeld", 1989)),
        series("simpsons", "The Simpsons 24/7", 982, Pick("The Simpsons", 1989)),
        series("futurama", "Futurama 24/7", 983, Pick("Futurama", 1999)),
        series("xfiles", "The X-Files 24/7", 984, Pick("The X-Files", 1993)),
        Def(
            "truecrime", "True Crime", 985, "series",
            listOf(Pick("Forensic Files", 1996), Pick("The First 48", 2004), Pick("Cold Case Files", 1999), Pick("American Justice", 1992), Pick("The New Detectives", 1996), Pick("Snapped", 2004), Pick("I (Almost) Got Away With It", 2010), Pick("The FBI Files", 1998)),
            ordered = true,
        ),
        series("forensic", "Forensic Files 24/7", 986, Pick("Forensic Files", 1996)),
        Def(
            "mob", "Mob Movies", 987, "movie",
            listOf(Pick("The Godfather", 1972), Pick("The Godfather Part II", 1974), Pick("Mean Streets", 1973), Pick("Scarface", 1983), Pick("Once Upon a Time in America", 1984), Pick("Goodfellas", 1990), Pick("King of New York", 1990), Pick("A Bronx Tale", 1993), Pick("Carlito's Way", 1993), Pick("Casino", 1995), Pick("Donnie Brasco", 1997), Pick("The Departed", 2006), Pick("American Gangster", 2007), Pick("The Irishman", 2019)),
            ordered = false,
        ),
        Def(
            "hood", "Hood Classics", 988, "movie",
            listOf(Pick("Boyz n the Hood", 1991), Pick("New Jack City", 1991), Pick("Juice", 1992), Pick("Menace II Society", 1993), Pick("Poetic Justice", 1993), Pick("Above the Rim", 1994), Pick("Friday", 1995), Pick("Dead Presidents", 1995), Pick("Set It Off", 1996), Pick("Belly", 1998), Pick("Training Day", 2001), Pick("Baby Boy", 2001), Pick("Paid in Full", 2002), Pick("ATL", 2006)),
            ordered = false,
        ),
        series("sopranos", "The Sopranos 24/7", 989, Pick("The Sopranos", 1999)),
        series("thewire", "The Wire 24/7", 990, Pick("The Wire", 2002)),
        series("lawandorder", "Law & Order 24/7", 991, Pick("Law & Order", 1990)),
        Def(
            "starwars", "Star Wars Saga", 992, "movie",
            listOf(Pick("Star Wars", 1977), Pick("The Empire Strikes Back", 1980), Pick("Return of the Jedi", 1983), Pick("Star Wars: Episode I - The Phantom Menace", 1999), Pick("Star Wars: Episode II - Attack of the Clones", 2002), Pick("Star Wars: Episode III - Revenge of the Sith", 2005), Pick("Star Wars: The Force Awakens", 2015), Pick("Rogue One: A Star Wars Story", 2016), Pick("Star Wars: The Last Jedi", 2017), Pick("Solo: A Star Wars Story", 2018), Pick("Star Wars: The Rise of Skywalker", 2019)),
            ordered = true,
        ),
        Def(
            "kaiju", "Godzilla & Kaiju", 993, "movie",
            listOf(Pick("Godzilla", 1954), Pick("King Kong vs. Godzilla", 1962), Pick("Mothra vs. Godzilla", 1964), Pick("Ghidorah, the Three-Headed Monster", 1964), Pick("Destroy All Monsters", 1968), Pick("Godzilla vs. Mechagodzilla", 1974), Pick("Godzilla vs. Destoroyah", 1995), Pick("Pacific Rim", 2013), Pick("Godzilla", 2014), Pick("Shin Godzilla", 2016), Pick("Godzilla: King of the Monsters", 2019), Pick("Godzilla vs. Kong", 2021), Pick("Godzilla Minus One", 2023)),
            ordered = false,
        ),
        Def(
            "batman", "Batman Movies", 994, "movie",
            listOf(Pick("Batman", 1989), Pick("Batman Returns", 1992), Pick("Batman: Mask of the Phantasm", 1993), Pick("Batman Forever", 1995), Pick("Batman & Robin", 1997), Pick("Batman Begins", 2005), Pick("The Dark Knight", 2008), Pick("The Dark Knight Rises", 2012), Pick("The Batman", 2022)),
            ordered = true,
        ),
        Def(
            "spiderman", "Spider-Man Movies", 995, "movie",
            listOf(Pick("Spider-Man", 2002), Pick("Spider-Man 2", 2004), Pick("Spider-Man 3", 2007), Pick("The Amazing Spider-Man", 2012), Pick("The Amazing Spider-Man 2", 2014), Pick("Spider-Man: Into the Spider-Verse", 2018), Pick("Spider-Man: Across the Spider-Verse", 2023)),
            ordered = true,
        ),
        Def(
            "horror", "Horror Classics", 996, "movie",
            listOf(Pick("Night of the Living Dead", 1968), Pick("The Exorcist", 1973), Pick("The Texas Chain Saw Massacre", 1974), Pick("Halloween", 1978), Pick("Friday the 13th", 1980), Pick("The Shining", 1980), Pick("The Evil Dead", 1981), Pick("The Thing", 1982), Pick("Poltergeist", 1982), Pick("A Nightmare on Elm Street", 1984), Pick("Hellraiser", 1987), Pick("Child's Play", 1988), Pick("Candyman", 1992), Pick("Scream", 1996)),
            ordered = false,
        ),
        Def(
            "unexplained", "The Unexplained", 997, "series",
            listOf(Pick("In Search of...", 1977), Pick("Unsolved Mysteries", 1987), Pick("MonsterQuest", 2007), Pick("Destination Truth", 2007), Pick("Ghost Adventures", 2008), Pick("Ancient Aliens", 2009), Pick("Mysteries at the Museum", 2010), Pick("Paranormal Witness", 2011)),
            ordered = true,
        ),
        series("twinpeaks", "Twin Peaks 24/7", 998, Pick("Twin Peaks", 1990)),
        series("pokemon", "Pokémon 24/7", 999, Pick("Pokémon", 1997)),
        series("naruto", "Naruto 24/7", 1000, Pick("Naruto", 2002)),
        series("onepiece", "One Piece 24/7", 1001, Pick("One Piece", 1999)),
        Def(
            "tarantino", "Tarantino", 1002, "movie",
            listOf(Pick("Reservoir Dogs", 1992), Pick("Pulp Fiction", 1994), Pick("Jackie Brown", 1997), Pick("Kill Bill: Vol. 1", 2003), Pick("Kill Bill: Vol. 2", 2004), Pick("Death Proof", 2007), Pick("Inglourious Basterds", 2009), Pick("Django Unchained", 2012), Pick("The Hateful Eight", 2015), Pick("Once Upon a Time... in Hollywood", 2019)),
            ordered = true,
        ),
        series("friends", "Friends 24/7", 1003, Pick("Friends", 1994)),
        series("boondocks", "The Boondocks 24/7", 1004, Pick("The Boondocks", 2005)),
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

    private var logoDir: java.io.File? = null

    internal fun init(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences("nuvio_channels", Context.MODE_PRIVATE)
        if (logoDir == null) {
            val dir = java.io.File(context.applicationContext.filesDir, "nuvio_channel_logos/$LOGO_VERSION").also { it.mkdirs() }
            logoDir = dir
            Thread({ defs.forEach { d -> runCatching { drawLogo(d, java.io.File(dir, "${d.id}.png")) } } }, "nuvio-channel-logos").start()
        }
    }

    /** The channel's logo (drawn on the TV the first time: its short name on a colour of its own), once it exists. */
    fun logoOf(id: String): String? {
        val file = java.io.File(logoDir ?: return null, id.removePrefix(ID_PREFIX) + ".png")
        return if (file.exists()) android.net.Uri.fromFile(file).toString() else null
    }

    private const val LOGO_VERSION = "v1"

    /** Short marks for the logos; the others use the channel's initials. */
    private val marks = mapOf(
        "dbz247" to "DBZ", "toonami" to "TOONAMI", "dbgt" to "GT", "daima" to "DAIMA", "dbsuper" to "SUPER", "dbmovies" to "DB\nMOVIES",
        "mha" to "MHA", "demonslayer" to "DEMON\nSLAYER", "ghibli" to "GHIBLI", "marvel" to "MARVEL", "lucy" to "LUCY", "twilightzone" to "TWILIGHT\nZONE",
        "unsolved" to "UNSOLVED", "kungfu" to "KUNG\nFU", "dawsons" to "DAWSON'S", "nick" to "NICK", "snick" to "SNICK", "cartoonnetwork" to "CN",
        "tgif" to "TGIF", "saturday" to "SAT\nAM", "anime90s" to "90s\nANIME", "adultswim" to "[as]", "blacksitcoms" to "CLASSIC\nSITCOMS",
        "martin" to "MARTIN", "freshprince" to "FRESH\nPRINCE", "seinfeld" to "SEINFELD", "simpsons" to "SIMPSONS", "futurama" to "FUTURAMA",
        "xfiles" to "X", "truecrime" to "TRUE\nCRIME", "forensic" to "FORENSIC\nFILES", "mob" to "MOB", "hood" to "HOOD\nCLASSICS",
        "sopranos" to "SOPRANOS", "thewire" to "THE\nWIRE", "lawandorder" to "L&O", "starwars" to "STAR\nWARS", "kaiju" to "KAIJU",
        "batman" to "BATMAN", "spiderman" to "SPIDEY", "horror" to "HORROR", "unexplained" to "?", "twinpeaks" to "TWIN\nPEAKS",
        "pokemon" to "POKÉ", "naruto" to "NARUTO", "onepiece" to "ONE\nPIECE", "tarantino" to "QT", "friends" to "FRIENDS", "boondocks" to "BOON\nDOCKS",
    )

    private fun drawLogo(d: Def, file: java.io.File) {
        if (file.exists()) return
        val size = 256
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val hue = ((d.id.hashCode() and 0x7fffffff) % 360).toFloat()
        val top = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.72f, 0.78f))
        val bottom = android.graphics.Color.HSVToColor(floatArrayOf((hue + 28f) % 360f, 0.85f, 0.42f))
        val bg = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), top, bottom, android.graphics.Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(android.graphics.RectF(8f, 8f, size - 8f, size - 8f), 44f, 44f, bg)
        val lines = (marks[d.id] ?: d.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()).split('\n')
        val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
            textAlign = android.graphics.Paint.Align.CENTER
            setShadowLayer(6f, 0f, 2f, 0x66000000)
        }
        // As big as fits: the widest line fills 80% of the badge.
        var px = 120f
        fun widest(): Float { text.textSize = px; return lines.maxOf { text.measureText(it) } }
        while (px > 20f && (widest() > size * 0.8f || px * lines.size * 1.05f > size * 0.7f)) px -= 4f
        text.textSize = px
        val lineH = px * 1.02f
        val firstBase = size / 2f - (lineH * (lines.size - 1)) / 2f + px * 0.36f
        lines.forEachIndexed { i, l -> c.drawText(l, size / 2f, firstBase + i * lineH, text) }
        val tmp = java.io.File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(file)
        bmp.recycle()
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
