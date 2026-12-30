# Music

NuvioPlusIPTV's Music, taken whole in the 1.2.0 port (`UPSTREAM_BASE`). It is a port of
[BitChord](https://github.com/kushagrasinghx/BitChord) (GPL-3.0; credit in the README and `MEDIA_CREDITS.md`).

- Code: `music-tv/` (its own source folder, built into the app). Keep it close to upstream's, so later releases port easily.
- The app's side: `app/src/main/java/com/nuvio/tv/mediaextras/` (one session per profile, own files, WebDAV, Navidrome,
  songs on the shared Downloads page).
- Its look is Nuvio's (`docs/THEME.md`), not upstream's: keep that when porting. Buttons, filters, player buttons,
  highlights, page headers and panels all come from `MusicControls.kt`; colours from `MusicPalette` (`MusicLook.kt`),
  text sizes from `MusicType`. Menus and pop-ups are `MuiMenu` / `NuvioDialog`. No page draws its own button.
- Larger tiles are in `MusicTiles.kt`: tall cards and mix tiles in their cover's own colour (`MusicArtColors.kt`), the
  two-column song list (`MusicLayoutShelf` picks it for songs) and the tab's name (`MusicTabTitle`).
- Home's hero (`MusicHero.kt`) shows picks from the first shelves; its picture is drawn behind the tabs by `MusicScreen`.
- A mix, album or playlist always opens its song list; only a song or Play starts anything. New (`MusicNewScreen`) and Liked Songs open
  from a card on Discover and Home (`MusicCardPage`), not from tabs.
- Search is nuTube's box (`youtube/NuTubeSearchBox.kt`) at the start of the top bar; `MusicSearchScreen.kt` is only the results. Before a search, `MusicTab.SEARCH` shows the moods.
- A page about one collection (album, playlist, artist, Liked Songs, History) is built from `MusicCollectionPage.kt`; what is
  behind it is a `MusicPageArt`, drawn behind the tabs by `MusicScreen`. Now Playing's right side is `MusicNowPlayingPanels.kt`, its lyrics
  `MusicLyricsPanel.kt`. A TV has the layout of a tablet on its side (cover and lyrics over the song and its buttons), with
  the name and the buttons in one row, as it is less tall (`NowPlayingHalves`, `NowPlayingSizes.low`).
- Music videos play in nuTube's player, never one of Music's own: `MusicVideoSession.kt` keeps the queue, the starting
  point and the way back to the song. The player's side is in `NuvioNavPlayerRoute.kt` and `NuTubeBackgroundPlayerHooks`.
- Phones: every page works by touch, upright and sideways (`MusicPageHeader`, `MusicPair`, `MusicTextAndActions` and
  `NowPlayingHalves` stack there). Upright, Now Playing is a layout of its own (`MusicNowPlayingUpright.kt`, with the parts it shares in
  `MusicNowPlayingControls.kt`), what is playing is `MusicMiniPlayer` along the bottom, and a collection's Back is in the top line (`MusicPageArt.back`). A new hold-OK menu needs `mobileHold` beside its key handler.
- Ours, not upstream's (keep them when porting): Emby / Jellyfin as a source (`MusicEmby*.kt`; song ids `emby:<id>`);
  Spotify (`MusicSpotify*.kt`, `SpotifyLoginActivity.kt`, `spotifyweb/`): sign in on Spotify's own page
  (`SpotifyLoginActivity`), and your playlists and Liked Songs are live pages in Home and Library, not copies.
  `MusicSpotifyLikes.kt` also keeps Liked Songs the same on both sides: Spotify's are added here, and a like or unlike here goes
  to Spotify (songs liked before the sign-in don't). It never unlikes after an incomplete or empty list. `spotifyweb/`
  is from BitChord Desktop Revived: an unseen WebView reads the web player's own token (never sign one ourselves, Spotify
  refuses those). The library shows straight from Spotify: a song's id is `sp:`
  and its Spotify id until it is needed, and it is queued, liked and saved under that. Before asking YouTube about a song, call
  `MusicSpotifyStore.matched`: it finds the YouTube Music song, remembers it and puts it in the library and the queue. The
  player does so for the song that plays and the next one. It takes only what is surely that song
  (`MusicSpotifyMatcher.sameSong`), never just the first result: that would play under the picked song's name. Never do it for a whole list: YouTube refuses that many searches.
  Library's Artists and Albums (`MusicLibraryGroups.kt`) group your songs by name, as Spotify's come without YouTube's ids;
  a page of your own songs has an id starting with `library:`.
  Lists can be thousands of songs: save them through `MusicSaver`, not on the main thread;
  Gemini picks (`MusicGemini*.kt`, `GeminiKeyStore.kt`): rows on Music's home, from your own key in Integrations.
  ListenBrainz (`MusicListenBrainz*.kt`): sent beside Last.fm by `MusicScrobbler.kt`, also to a server that speaks its language.
