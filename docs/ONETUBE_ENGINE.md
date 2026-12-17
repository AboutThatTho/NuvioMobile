# OneTube engine (MediaServiceCore): pinning plan

Decision (Dec 16): OneTube stays bundled. SmartTube's engine (MediaServiceCore + SharedModules, MIT) is pinned
unchanged, so a YouTube fix upstream reaches us by moving the pin, not by hand-copying. Music plays through the same
engine (streams, sign-in, library: `MusicStreamResolver`, `MusicAccountRepository`), so this comes before the Music
redesign's P2.5.

## Where we are (audit, Dec 16)

`mediaservicecore/` is a copy, not a submodule, with our own Gradle files. Closest upstream:
MediaServiceCore `4010903f` (Nov 6; 370 of 408 source files identical) and SharedModules `5b6b5d1` (Nov 2).
Since then we deleted 92 unused upstream files (cleanup pass, `73eaf6d`) and changed 44, added 1:

| Kind | Files | Under a pin |
|---|---|---|
| OkHttp 4 syntax (`response.code` for `code()`) | 6 Kotlin files, `DohProviders`, `RetrofitOkHttpHelper` | Not needed if the engine compiles against OkHttp 3's API (to check) |
| Clean-up (commons-io, unused strings, deleted files) | `FileHelpers`, `JsonPathSkipTypeAdapter`, 4 `strings.xml` | Not needed: upstream compiles as is; R8 drops what we don't reach |
| Already upstream | `invalidatePlaybackCache` (= `invalidateFormatCache`), `RxHelper` | Done (Dec 17): back to SmartTube's |
| General fixes SmartTube could take | sign-in polling backoff and Cancel (`AuthService`), account-list retries and token-only sign-in (`YouTubeAccountManager`), comment replies (`CommentsResult`, `CommentGroupImpl`, `CommentItemImpl`), channel cards in lockups (`CommonHelper`, `CommonItems`, `ItemWrapper`), subtitle labels in the MPD, translation languages merged (`VideoInfoService`, `InnertubeService`), visitor data per client (`ClientVisitorService`, `VideoInfo*`), visionOS user agent, `getPlaylist`, `refreshAccounts`, `getNewestCommentsKey`, VPN-bypass socket factory (`OkHttpManager`), device region default (`LocaleManager`) | Patch, then offer upstream as pull requests; each one merged is a patch dropped |
| Ours only | multi-profile `exportAccounts`/`importAccounts`, `YouTubeMediaItem.fromIds`, public `AppClient`, `resetPlaybackClient`, region override, "Liked music" title for Music | Patch for good, or move into app code where the API allows |
| Was older, not ours | `WatchNextHelper`, `MediaItemMetadataImpl`, `CommonItems`, `VideoInfoApiHelper` came from SmartTube versions before the pin (missing its Nov 2 subscription-status fix) | Done (Dec 17): SmartTube's fix taken |

## How it works (step 1 done, Dec 16)

- `third_party/MediaServiceCore` is a git submodule, now at `47997979` (Dec 16; it pins SharedModules `3ba376d`
  itself). Never edit it. Clone with submodules (GitHub Desktop does; on the command line `git submodule update --init --recursive`).
- `mediaservicecore/<module>/` keeps our Gradle file, manifest, resources, assets and native libraries. Its Java and
  Kotlin come from the pin.
- Our changed files (39) and our one added file live in `mediaservicecore/<module>/ours/`, at the same paths.
  `mediaservicecore/engine-files.txt` lists them, each with a fingerprint of the SmartTube file ours was made from,
  plus the 73 SmartTube files we don't compile.
- `prepareEngineSources` (root `build.gradle.kts`) puts the pin's sources, minus those, plus `ours/`, in
  `build/engine/<module>`, which the modules compile. If SmartTube's copy of a file we changed no longer matches its
  fingerprint, the build stops and names it. No git or other tool is needed at build time.
- Step 1 compiles exactly the sources we had before (checked file by file), so nothing should behave differently.

## Moving the pin

1. In `third_party/MediaServiceCore`, check out the new commit (and `git submodule update` for SharedModules).
2. Build. For each file the build names: merge SmartTube's change into ours, put the new fingerprint (the build
   prints it) on its line. A file SmartTube removed or moved shows as "missing".
3. If a new SmartTube file doesn't compile because it needs one we don't compile, take it off the `removed` list.
4. Test OneTube and Music (sign-in, playback, comments, Liked Music), then release.

## Bumps

- Dec 17: `4010903f` to `47997979` (45 commits: client switching moved to `FormatInfoWrapper`, PoToken and embed
  fixes, subscription status). 16 of our files merged, 4 by hand: `AppClient` (kept public), `CommonHelper` (channel
  cards plus SmartTube's mix and Shorts checks), `VideoInfoService` (visitor id per client, after SmartTube's embed
  visitor), `VideoInfoApiHelper`. "VisionOS first" moved into `FormatInfoWrapper`. `WatchNextHelper` and `RxHelper`
  went back to SmartTube's. App calls renamed: `invalidateFormatCache()`, `warmUpCacheIfNeeded()`.
