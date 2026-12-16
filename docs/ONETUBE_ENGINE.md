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
| Already upstream | `invalidatePlaybackCache` (= `invalidateFormatCache`), `RxHelper` | Switch our call to upstream's name |
| General fixes SmartTube could take | sign-in polling backoff and Cancel (`AuthService`), account-list retries and token-only sign-in (`YouTubeAccountManager`), comment replies (`CommentsResult`, `CommentGroupImpl`, `CommentItemImpl`), channel cards in lockups (`CommonHelper`, `CommonItems`, `ItemWrapper`), subtitle labels in the MPD, translation languages merged (`VideoInfoService`, `InnertubeService`), visitor data per client (`ClientVisitorService`, `VideoInfo*`), visionOS user agent, `getPlaylist`, `refreshAccounts`, `getNewestCommentsKey`, VPN-bypass socket factory (`OkHttpManager`), device region default (`LocaleManager`) | Patch, then offer upstream as pull requests; each one merged is a patch dropped |
| Ours only | multi-profile `exportAccounts`/`importAccounts`, `YouTubeMediaItem.fromIds`, public `AppClient`, `resetPlaybackClient`, region override, "Liked music" title for Music | Patch for good, or move into app code where the API allows |
| Unclear | `WatchNextHelper`, `MediaItemMetadataImpl`, `CommonItems` lack upstream's newer subscribe-button parsing | Check whether we reverted it on purpose |

## Plan

1. Submodules `third_party/MediaServiceCore` (with its `SharedModules`) at a recent upstream commit, never edited.
2. Our Gradle files stay in `mediaservicecore/<module>/` and point their sources at the submodule.
3. Our changes become `mediaservicecore/patches/*.patch`, applied to a build copy before compiling. A patch that no
   longer applies fails the build with its name, so a bump never ships half-patched.
4. Moving the pin: bump the submodule, build, fix any patch that failed, test OneTube and Music, release.
5. Offer the general fixes upstream; drop each patch once it's in a pinned commit.
