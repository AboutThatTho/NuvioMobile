# Music

NuvioPlusIPTV's Music, taken whole in the 1.2.0 port (`UPSTREAM_BASE`). It replaced Nuvio One's version, so Emby as a
music source, Spotify playlist import and Gemini picks are gone. It is a port of
[BitChord](https://github.com/kushagrasinghx/BitChord) (GPL-3.0; credit in the README and `MEDIA_CREDITS.md`).

- Code: `music-tv/` (its own source folder, built into the app). Keep it close to upstream's, so later releases port easily.
- The app's side: `app/src/main/java/com/nuvio/tv/mediaextras/` (one session per profile, own files, WebDAV, Navidrome,
  songs on the shared Downloads page).
- Its long-press menus and confirmations are Nuvio's (`docs/THEME.md`), not upstream's: keep that when porting.
