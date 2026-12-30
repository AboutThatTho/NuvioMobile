package com.nuvio.tv.music

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import java.util.Locale

/** The page of an artist or album made up of your own songs: one of these and the group's key. */
private const val LIBRARY_ARTIST = "library:artist:"
private const val LIBRARY_ALBUM = "library:album:"

/** Whether [browseId] is a page of your own songs, not YouTube Music's. */
internal fun isLibraryPage(browseId: String) = browseId.startsWith(LIBRARY_ARTIST) || browseId.startsWith(LIBRARY_ALBUM)

/** Your songs by one artist or from one album. */
internal class MusicGroup(val pageId: String, val name: String, val artist: String, val songs: List<Song>) {
    val type get() = if (pageId.startsWith(LIBRARY_ARTIST)) BrowseType.ARTIST else BrowseType.ALBUM
    val picture get() = songs.firstNotNullOfOrNull { it.thumbnailUrl }
}

/** Every song you keep, each once: liked, downloaded or in a playlist made here. */
internal fun yourSongs(liked: List<Song>, accountLiked: List<Song>, downloaded: List<Song>, playlists: List<StoredPlaylist>): List<Song> =
    (allLiked(liked, accountLiked) + downloaded + playlists.flatMap { list -> list.songs.map { it.toSong() } }).distinctBy { it.videoId }

/**
 * [songs] by artist, in their order. Told by name, as Spotify's songs come without YouTube Music's ids; a song by several
 * is with the first. Slow for thousands of songs: not on the main thread.
 */
internal fun byArtist(songs: List<Song>): List<MusicGroup> = songs.filter { it.artist.isNotBlank() }.groupBy(::artistOf).map { (key, own) ->
    // "Black Pumas" rather than "Black Pumas, Lucius".
    val name = own.minBy { it.artist.length }.artist
    MusicGroup(LIBRARY_ARTIST + key, name, name, own)
}

/** [songs] by album, as [byArtist]. Editions of an album are one. */
internal fun byAlbum(songs: List<Song>): List<MusicGroup> = songs.filter { !it.albumName.isNullOrBlank() }.groupBy { albumOf(it) + "|" + artistOf(it) }.map { (key, own) ->
    MusicGroup(LIBRARY_ALBUM + key, own.minBy { it.albumName!!.length }.albumName!!, own.minBy { it.artist.length }.artist, own)
}

private fun artistOf(song: Song) = MusicMatchKeys.artistKey(song.artist).ifEmpty { song.artist.trim().lowercase(Locale.ROOT) }
private fun albumOf(song: Song) = MusicMatchKeys.titleKey(song.albumName.orEmpty()).ifEmpty { song.albumName.orEmpty().trim().lowercase(Locale.ROOT) }

/** What the page [pageId] shows of [songs]: its own, and for an artist the albums they are from, under [albumsTitle]. */
internal fun libraryPage(pageId: String, songs: List<Song>, albumsTitle: String): Pair<List<Song>, List<HomeShelf>> {
    if (pageId.startsWith(LIBRARY_ALBUM)) return byAlbum(songs).firstOrNull { it.pageId == pageId }?.songs.orEmpty() to emptyList()
    val own = byArtist(songs).firstOrNull { it.pageId == pageId }?.songs.orEmpty()
    val albums = byAlbum(own).map { ShelfItem(it.name, it.artist, it.picture, videoId = null, browseId = it.pageId) }
    return own to if (albums.isEmpty()) emptyList() else listOf(HomeShelf(albumsTitle, albums))
}
