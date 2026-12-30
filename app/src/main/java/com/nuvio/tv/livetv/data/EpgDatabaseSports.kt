package com.nuvio.tv.livetv.data

import android.database.sqlite.SQLiteDatabase
import com.nuvio.tv.livetv.data.EpgDatabase.SportsRowsInfo
import com.nuvio.tv.livetv.data.EpgDatabase.SportsRowsWriter

internal fun EpgDatabase.ensureSportsTables(db: SQLiteDatabase) {
    db.execSQL(
        """CREATE TABLE IF NOT EXISTS sports_rows (
            ch TEXT NOT NULL, start INTEGER NOT NULL, stop INTEGER NOT NULL, title TEXT NOT NULL,
            descr TEXT, cat TEXT, nt TEXT NOT NULL, nd TEXT NOT NULL)"""
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS sports_rows_start ON sports_rows(start)")
    db.execSQL("CREATE TABLE IF NOT EXISTS sports_words (w TEXT PRIMARY KEY)")
}
/** The sports-shows table's details, or null when there's none (never built, or being rebuilt). */
fun EpgDatabase.sportsRowsInfo(): SportsRowsInfo? = runCatching {
    readableDatabase.rawQuery("SELECT v FROM meta WHERE k = 'sports_rows'", null).use { c ->
        if (!c.moveToFirst()) return@use null
        val stamp = c.getString(0) ?: return@use null
        val f = stamp.split('|')
        if (f.size < 4) null else SportsRowsInfo(stamp, f[0].toLong(), f[1].toLong(), f[2].toLong(), f[3].toInt(),
            f.getOrNull(5)?.toIntOrNull() ?: 0, f.getOrNull(6)?.toLongOrNull() ?: Long.MAX_VALUE,
            f.getOrNull(7)?.toIntOrNull() ?: Int.MAX_VALUE, f.getOrNull(8)?.toLongOrNull() ?: Long.MAX_VALUE)
    }
}.getOrNull()
/** The words the sports-shows table was built for (every show naming one of them is in it). */
fun EpgDatabase.sportsRowsWords(): Set<String> = runCatching {
    val out = HashSet<String>()
    readableDatabase.rawQuery("SELECT w FROM sports_words", null).use { c -> while (c.moveToNext()) out += c.getString(0) }
    out
}.getOrDefault(emptySet())
fun EpgDatabase.startSportsRows(): SportsRowsWriter = SportsRowsWriter()

/**
 * The first and last stored title of every guide channel a playlist channel points at: enough to see what
 * alphabets the guide is written in, without reading it all.
 */
internal fun EpgDatabase.forEachChannelTitle(onTitle: (String) -> Unit) {
    val db = readableDatabase
    val gids = db.rawQuery("SELECT DISTINCT gid FROM chan ORDER BY gid", null)
        .use { c -> ArrayList<Long>(c.count).also { while (c.moveToNext()) it += c.getLong(0) } }
    // A few hundred at a time, so an answer never needs a second read of the database.
    for (batch in gids.chunked(400)) {
        val these = "WHERE gid IN (${batch.joinToString(",")}) GROUP BY gid"
        db.rawQuery("SELECT title FROM listings WHERE rowid IN " +
            "(SELECT min(rowid) FROM listings $these UNION SELECT max(rowid) FROM listings $these)", null
        ).use { c -> while (c.moveToNext()) onTitle(c.getString(0)) }
    }
}
