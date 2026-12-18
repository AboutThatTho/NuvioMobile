# Music redesign

Music is being redrawn to look like BitChord Desktop, Revived (`Bntagaaa/BitChord-Desktop-Revived`, GPL-3.0),
adapted for a TV remote. The playback and data layers stay; the screens are rebuilt one at a time. Revived is a
design reference, not a dependency (its README: revival in progress, test builds only). Its desktop Compose
assumes a mouse, so expect to rewrite for focus, 10-foot sizes and `tv-material`.

Owner screenshots of Revived (20, Dec 16) show the owner's account and playlists: **never commit them.** Ask for
them when a screen's design needs them.

## Decisions

| ID | Decision |
|---|---|
| D1 | **A middle ground between Nuvio's theme and BitChord's look** (owner, Dec 16; exception in `docs/THEME.md` section 1). Nuvio supplies the structure and the user's choices; the album art supplies the colour. See "Look". |
| D2 | Keep the data and playback layer (`MusicPlayer`, `MusicPlaybackService`, `MusicQueueStore`, `MusicViewModel` state, `com.music.bitchord`). Rebuild the UI screen by screen. |
| D3 | No Nuvio One code. Its TV concepts are kept as requirements ("TV requirements") and written fresh. |
| D4 | No relay server or hosted service. The listening party stays on the LAN. |
| D5 | Revived's source add-ons (JioSaavn, add-on lossless, Dolby Atmos source choice) are out of scope. |
| D6 | **Performance comes first.** Every effect has a cheap version and a lighter one for low-memory TVs (`MemoryBudget.isLowRamTier`). See "Effects". |
| D8 | **Engine code is pinned, unchanged** (Brock's plan, Dec 16). YouTube Music data comes from BitChord's `shared` module as a pinned git submodule; we never edit it. Our screens and the glue are the only code of ours. See "Music source". |
| D7 | **The mini player is Nuvio's Now Playing card** (`HomeNowPlayingCard`), top right, as on Home (owner, Dec 16). See "Mini player". |

## Music source (D8)

Rule: never edit upstream code. It comes in unchanged, pinned to an upstream commit; a sync is moving the pin.

Done (P2.5, Dec 17): BitChord is the submodule `third_party/BitChord`, pinned at `7fea3d11` (v1.11.1, Dec 17; GPL-3.0).
`bitchord/engine-files.txt` lists the 38 files we compile (only those: the rest of `shared` needs InnerTubeX and
NewPipe, and Music plays through SmartTube's engine). Since 1.11, `Http` also brings in BitChord's proxy routing
(`proxy/`, off unless configured, which we never do) and its YouTube IPv4 guard (`YouTubeAddressFamily`), with their
helpers. Our versions of 6 files are in `bitchord/shared/ours/`, each with a fingerprint of BitChord's version, and the
build stops with the file's name if BitChord's version moves (same mechanism as the engine, `prepareBitchordSources`
in the root `build.gradle.kts`). Packages are unchanged (`com.music.bitchord`). A pin bump: move the submodule, rebuild
each `ours` file from BitChord's new version plus our edits, update the fingerprints, and add any file the list now
needs.

Our edits, small: `newReleases()` and `charts()` in `YtMusicRepository`, `@Serializable` on five models (`Models.kt`),
Android-safe `Base64` (API 24) in `Innertube`, the `\p{Mn}` regex in `ArtistCredits`, and an object instead of a
`Dns` lambda in `YouTubeAddressFamily` (OkHttp 4: BitChord uses 5). `TopPicks.kt` is BitChord's minus the `TopPick`
card class (it needs code we don't compile). Library search (`SearchFilter.LIBRARY`, new in 1.11) is hidden from
the search chips until Search is rebuilt.

- Checked Dec 16: upstream BitChord has `shared/` as its own Kotlin Multiplatform library (InnerTube client,
  models, lyrics; 163 files), apart from its `app`, `tv`, `sharedUi` and `wearos` modules. So it can be a submodule.
- Not checked: that our Gradle can build `shared/` from our own small build file (it uses the Android library and
  multiplatform plugins); what its API returns for Radio mixes, stats and subscriptions (P3, P6).
- Our edits move out, in this order: a workaround in our code; else a pull request to BitChord; last resort a small
  patch the build applies.
- Screens talk to the pinned client only through our own thin layer (`MusicViewModel` and below), so a renamed
  upstream type is fixed in one place.
- CI skips the submodule folders (code map, file size, hard-coding checks). The APK size check still applies.
- Upstream BitChord also has a `tv/` Compose-for-TV module (55 files): a design reference for P2 to P5.
- OneTube follows the same rule with SmartTube's MediaServiceCore, and goes first: Music plays through that engine. See `docs/ONETUBE_ENGINE.md`.

## Look

From Nuvio, so Music follows Settings → Appearance and stays one app:

- Accent: the user's theme colour (`NuvioTheme.colors`: `secondary`, `accentGradient`, `focusRing`) for the selected
  tab bar, progress, toggles and focus. Music's own purple goes.
- Font: the user's app font (`AppFont`). `MusicSans` / `MusicDisplay` go; Music's display feel comes from larger,
  heavier title styles built on `NuvioTheme.textStyles`.
- Surfaces: Nuvio's background, card, panel and field colours. Menus are `NuvioMenuDialog`, dialogs `NuvioDialog`,
  settings pages Nuvio's settings rows.

Music's own, in a named set `MusicLook` (like `SportsLook`: built on `NuvioColors` / `NuvioPrimitives`, no
literals in screens). It replaces `MusicPalette` (`MusicComponents.kt`):

- **Art colour:** each cover's main colour tints its card gradient, its glow, the Now Playing background and the
  detail page header. It changes with every song, so it never fights the user's accent.
- **Shapes and sizes:** large page titles, rounder cards, pill tabs and buttons, a white pill for the main action
  (Play), circular buttons for the rest. Shapes cost nothing to draw.

Art colour: computed once per image from a tiny decode (about 32 px), off the main thread, cached by image URL.
No palette library (APK size, `scripts/check-apk-size.sh`).

## Effects

| Revived | Here | Low-memory TVs |
|---|---|---|
| Blurred art behind Now Playing | The cover loaded at about 48 px and scaled up with filtering: reads as a soft blur, drawn once per song. No `RenderEffect`. | A two-stop gradient in the art colour |
| Coloured glow around covers | A static radial gradient in the art colour | Same |
| Lyrics blurred by distance from the current line | Alpha and a slight scale falloff | Alpha only, no animation |
| Colour shift on a new song | Animate the one gradient colour | Switch at once |
| Frosted mini player | Nuvio's Now Playing card (solid) | Same |
| Art-tinted tall cards | Image plus one gradient drawn over it | Same |

Mood and genre tile covers (each is a request for the mood's page): fetched ahead in the background once Music has finished loading Home
(`MusicMoodCovers.prefetch`: one at a time, a pause between, first tiles first; on a low-memory TV only once Search is
opened), kept a week, the image warmed into the disk cache; tiles never fetch, they read the store and fade the cover
in. It only runs while Music is open. The repository parses on the shared IO pool, so it is kept light by being small.

Also: focus scale only through `graphicsLayer`; `LazyRow` / grids with keys; images requested at their drawn size;
idle screens draw no frames (check with `dumpsys gfxinfo`, as for Sports).

## Navigation

**No left-hand menus in Music** (owner, Dec 16). Nuvio's side menu is the only one. Anything a left column or
vertical list of actions does becomes horizontal navigation in the page (pill tabs, chips, a button row), as long
as it doesn't clutter the page. What doesn't fit goes behind a button in a sensible place that opens a
`NuvioMenuDialog` or a dropdown. Content (a list of songs, settings rows) may still scroll vertically.

Revived's sidebar maps to:

| Revived sidebar | Here |
|---|---|
| Home, New, Search, Radio, Library | The top pill tabs (`MusicNavigationPill`). `MusicTab`: Home, New, Search, Radio, Library, Local (Dec 17). Explore became New (releases, charts) and Search's moods; Discover became Radio. Local goes into Library's chips (P6). |
| History, Downloads, Local Music | Chips inside Library (History is today's Recents) |
| Playlists, Spotify playlists | Library → Playlists, grouped by source (YouTube Music, Spotify, local) |
| Sign in / account, Settings | The top bar's account and gear buttons; the QR sign-in is unchanged (`YouTubeAccountViewModel`, `AccountScope.MUSIC`) |
| Collapse, window controls | Dropped |

Left on the first item of a row or tab opens Nuvio's side menu (`LocalOpenSidebar`). Every screen leaves with the
D-pad and Back; Back returns focus where it came from.

## Mini player

Music's mini player is Home's Now Playing card itself (reused, not copied): `NowPlayingCardHost`
(`HomeNowPlayingCard.kt`), fed by Music's own player (`MusicNowPlayingCard`), so it shows whenever a song is loaded,
paused or not. Same look and behaviour as in Home's top bar, in the **top right** of Music's top bar. It replaces
Music's own chip and Revived's floating bottom pill. (`NowPlayingChip` stays for Home's fallback Music pill, shown
when the Home card is switched off in Settings.)

- Top right corner, the account and settings buttons under it. The tabs scroll and slide left to make room when a
  song appears; with no song the buttons stay on the right edge.
- Done: the card slides in from the right edge in Music. Not done: sliding between Home and Music as one element.
  The two are separate screens, so that needs a shared-element transition in `NuvioNavHost`, which is over the size
  cap and can't grow; it needs the host split first.
- What a TV doesn't need is dropped: picture-in-picture, output picker, volume (the TV's own).
- Lyrics and queue shortcuts: from Now Playing (OK on the card opens it).

## Screens

For each: Revived screenshot numbers (owner's set), then the TV version. Check the existing file first.

- **Home** (#11, #20): Top Picks as tall art-tinted portrait cards; Recents as a two-column compact list ("..." is
  hold OK or the Menu key, opening a `NuvioMenuDialog`); Find Your Mood tiles with Show All. `MusicHomeScreen`,
  `MusicHomeRows`.
- **New** (#12): New albums & singles (square art), Trending (two columns), New music videos (wide cards). Look at
  `MusicExploreScreen`, `MusicDiscoverScreen`.
- **Search and moods** (#17, #16): centred search pill, Moods & moments and Genres as art-tinted tiles; a mood opens
  shelves of square cards. Keep today's typeahead, filters and TV keyboard. `MusicSearchScreen`, `MusicExploreScreen`.
- **Radio** (#5): six large mix tiles, Your Mixes, themed shelves. Ship with what `YtMusicRepository` and the
  account home return; verify before promising each row.
- **Library** (#3): pill tabs (Playlists, Albums, Artists, Subscriptions) replace `MusicLibraryRail` (330 dp, the
  only second left menu in Music); four stat cards (minutes, top artist, song, album; verify `MusicListeningStore`);
  Sort as a `NuvioMenuDialog`; grid below. In-library search can wait.
- **Playlist / album** (#1, #18): large cover with an art-colour glow (2×2 collage for mixed playlists), title, type
  line, shuffle (circle), Play (white pill), download (circle), more; then Song, Artist, Album, Time rows.
  `MusicDetailScreen`.
- **Artist** (#14, #15): photo header fading into the page, name centred, follow, Play, shuffle; Latest Release,
  Top Songs (three columns), Albums, Singles & EPs.
- **Now Playing** (#2, #13): art-colour background (see Effects); cover, "Playing from", title, artist · album,
  like, more; progress with times; shuffle, previous, play/pause, next, repeat; synced lyrics at the right, current
  line large. Tabs: Lyrics, Queue (Output dropped). `MusicNowPlayingScreen` is 1,433 lines: split before adding.
- **Settings** (#4, #19, #9, #10): grouped sections with labels, Nuvio's settings rows; sub-pages with a back row and
  large title. Groups: Account & integrations, Listen together, Music sources, Audio quality, Downloads, Playback,
  Content preferences, Appearance, Performance, Local Music. Settings search is optional. `MusicSettingsScreen`.
- **Account & integrations** (#6): YouTube Music accounts, Spotify, scrobbling (Last.fm; ListenBrainz token and a
  custom server are new). Typing goes through the phone link (QR). No Discord (no client on Android TV).
- **Listen together** (#7): reskin `MusicPartyScreen`; keep the LAN model (D4). Its 360 dp left column goes: the
  QR and status become a header card, the stacked buttons (approval, skip, clear, end) a horizontal button row.
- **First run** (#20): a `NuvioDialog`: Connect YouTube Music, Connect Spotify (both start the existing QR flows),
  Skip For Now, and a line that both can be done later in Settings.

Keep, though Revived has none: Navidrome, Emby, WebDAV, Spotify import, Gemini picks, downloads and offline play,
Google Drive upload and the LAN share page, the party, local scanning. Their home: Library chips, Settings,
Integrations.

Dropped (desktop only): window controls, picture-in-picture window, WASAPI/ASIO and Windows audio settings, Cross
Control, Discord rich presence, hover states. Automix and true crossfade need overlapping playback and analysis:
not part of the redesign.

## TV requirements (Nuvio One concepts, written fresh)

- Everything works with the D-pad: settings rows change with Left/Right, move with Up/Down; focus ring on every item.
- Now Playing card in Music's and Home's top bars (`HomeTopBarPlayingSlot`).
- Background playback with a media session; remote and Bluetooth Next/Previous go to the queue.
- Queue, song, position, repeat and shuffle survive a restart; reopening shows the song paused.
- Screen kept awake while music plays.
- Phone link for typing credentials: a short-lived LAN page, QR code, one-shot token.
- Offline playback from downloads, including a cold start with no network.

## Audit (Dec 16, P0)

- Left-hand panes: `MusicLibraryRail` (filters and New Playlist) and `MusicPartyScreen`'s left column (QR, status
  and a vertical stack of action buttons). Both go. Settings, Integrations, Downloads, Sources, Navidrome, Emby,
  WebDAV and Account are a header row over one column.
- Hard-coding baseline: 27 music files, 28 text, 380 sizes, 201 colours. Each rebuilt screen lowers it
  (`check_hardcoded.py --update`); `MusicLook` replaces `MusicPalette`.
- Files near the cap: `MusicNowPlayingScreen` 1,433, `MusicScreen` 1,229, `MusicPlayer` 1,217,
  `MusicViewModel` 1,077, `MusicNavidromeScreen` 1,036, `MusicPartyScreen` 1,004.

## Phases

Each phase is small commits that build and pass `gen_map.py --check` and `check_hardcoded.py`.

- [x] P0: decisions and audit (this file).
- [x] P1 (Dec 16): `MusicLook` replaces `MusicPalette` in every Music file (teal → `positive`, coral → `error`);
      the Music font (Schibsted Grotesk) and its four font files removed, so Music uses the user's app font;
      Nuvio's focus ring on the shared cards, rows and pills; `artworkColor()` (`ui/components`) and
      `MusicArtColors`; Now Playing's background and record take the cover's colour. New components (tall card,
      mood tile, stat card, pill tabs) come with the phase that first uses them, not ahead of it.
- [x] P2 (Dec 16): the card in the top right (`MusicNowPlayingCard` on the shared `NowPlayingCardHost`), tabs scroll
      and make room for it. The side-menu handoff on Left (first tab) was already there. Moved to later phases: the
      New and Radio tabs (P3, with their screens: a tab with no screen is a dead end) and Library chips (P6).
- [x] P2.5 (Dec 17): BitChord's `shared` pinned as a submodule, our files beside it; moved to BitChord's latest
      (v1.11.1, `7fea3d11`) with our edits re-applied.
- [x] P3 (Dec 17, not yet compiled): tabs Home, New, Search, Radio, Library, Local. `MusicTiles.kt`: tall art-tinted
      card, two-column compact list (hold OK on a song: Play / Add to Queue, `MusicSongMenu`), mix tile, page header;
      `MusicMoods.kt`: mood tile, mood browser, mood page, Home's "Find Your Mood" row with Show All. Home: Quick
      Picks as tall cards, Jump Back In and YouTube's song shelves as the compact list, hero in the cover's colour.
      New: releases and charts. Search: centred pill, moods and genres before anything is typed. Radio: Discover
      Weekly and Daily Mixes as six mix tiles, then Release Radar and Fans Also Like. Not done: Radio rows from the
      account's own YouTube Music mixes (needs a signed-in account to see what it returns; Home's "From YouTube"
      shelves already show them).
- [ ] P4: playlist / album, artist.
- [ ] P5: Now Playing and lyrics (split the file first).
- [ ] P6: Library: rail removed, pill tabs, Albums and Subscriptions, stat cards. Per-screen white focus borders
      move to Nuvio's ring as each screen is rebuilt (P3 to P7).
- [ ] P7: settings and integrations, party reskin, ListenBrainz and custom scrobbling, first run.
- [ ] P8: replaced screens and `MusicPalette` / `MusicSans` deleted; `docs/MUSIC.md`, `docs/INDEX.md` and
      `music/CLAUDE.md` updated; baseline profile; low-memory pass; manual test list in `docs/MUSIC.md`.

Done for every screen: reachable with the D-pad, no dead ends, Back returns focus, Home key works, strings in
resources, no new hard-coding, no file over the cap, replaced code deleted.

## Credits

BitChord by kushagrasinghx (GPL-3.0); BitChord Desktop, Revived by Bntagaaa (GPL-3.0, not endorsed by the original
author). Add Revived to the README credits next to BitChord. Anything copied by hand from Revived names its tag or
commit in the commit message (`LAUNCHER_RULES.md` section 0).
