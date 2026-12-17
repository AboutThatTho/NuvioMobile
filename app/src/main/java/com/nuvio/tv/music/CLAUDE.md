# music/ (the Music section)

From Nuvio One (hard fork: ours now). Files and declarations: `docs/MAP.md`. `com.music.bitchord` (next to `com.nuvio`)
is the YouTube Music client it uses (`data/innertube`, `auth`). It is BitChord's, pinned unchanged in
`third_party/BitChord`; our changes are in `bitchord/shared/ours/`. See `docs/MUSIC_REDESIGN.md` ("Music source").

- Playback: `MusicPlayer`, `MusicPlaybackService` (media session, background), `MusicQueueStore`, `MusicStreamResolver`,
  `MusicEqualizer*`, `MusicLosslessOutput`.
- Screens: `Music*Screen.kt` (Home, New, Search, Radio, Library, Now Playing, Settings, ...); tiles from the redesign
  in `MusicTiles.kt`, moods in `MusicMoods.kt`, state in `MusicViewModel`;
  shared pieces in `MusicComponents.kt`, Home rows in `MusicHomeRows.kt`.
- Sources: YouTube Music (`YtMusicRepository` in bitchord), local files (`LocalMusicRepository`), Emby, Navidrome,
  WebDAV, Spotify playlist import (`MusicSpotify*`, `spotifyweb/`), add-ons (`MusicAddons`).
- Extras: Gemini picks (`MusicGemini*`, `MusicCurator`), lyrics, scrobbling, downloads, listening party (`MusicParty*`),
  phone link (`MusicPhoneLinkPanel`, `MusicShareServer`).
- Strings: `res/values/strings_music*.xml`.
- Redesign in progress: `docs/MUSIC_REDESIGN.md` (look, effects, phases). Read it before changing a screen.
