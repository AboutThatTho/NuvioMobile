# UI audit: coverage

Written by hand after looking. *live*: opened on an emulator and its picture looked at. *test*: not opened, but a page test draws it and
that picture was looked at or its layout is checked. *none*: that setup has no such page. *blocked*: can't be opened here (why is in the note).
**not looked at** is still to do.

In all: 273 live, 39 test, 43 none, 35 blocked, 135 not looked at.

## Frame of the app

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Side menu, open | live | none | live | none | live |  |
| Side menu, collapsed style | live | none | none | none | none | a phone has one style |
| The menu's round button | none | none | live | none | live |  |
| Home's top bar | live | live | live | live | live |  |
| Gear panel | live | none | live | none | live | an upright tablet has the More sheet |
| Notifications | test | **not looked at** | **not looked at** | **not looked at** | **not looked at** | `NotificationsDrawerTest`; on the TV it asks for Android's permission first: seen |
| Bottom bar | none | live | none | live | none |  |
| More sheet | none | live | none | live | none |  |
| Back row | none | live | none | live | none |  |
| Update banner | blocked | blocked | blocked | blocked | blocked | test builds never offer an update |

## Watching

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Home, Modern | live | live | live | live | live |  |
| Home, Grid | live | none | none | none | none | TV only: a phone has its own Home |
| Home, Classic | live | none | none | none | none | the same |
| Search | live | live | live | live | live |  |
| Library, Saved | live | live | live | live | live |  |
| Library, Cloud | live | live | live | live | live | only its empty page: no account |
| Library filter menus | live | test | **not looked at** | test | **not looked at** |  |
| Title page | live | live | live | live | live |  |
| Episodes | live | live | live | test | live | `episodes-*` saved pictures on all five |
| Episode menu | live | test | test | test | test | the shared menu, drawn on all five |
| Sources | live | live | **not looked at** | **not looked at** | **not looked at** | `StreamListFilterMenuTest` |
| Person | blocked | blocked | blocked | blocked | blocked | the test build has no TMDB key |
| Studio | blocked | blocked | blocked | blocked | blocked | the same |
| See All | **not looked at** | live | live | live | live |  |
| Collections | **not looked at** | live | live | live | live | empty: none made |
| Collection editor | **not looked at** | live | live | **not looked at** | **not looked at** |  |
| Discover | live | live | live | live | live |  |
| Discover, Channels | test | live | live | live | live | `DiscoverPagesTest` |
| Discover: ask, taste, mixes | live | test | **not looked at** | **not looked at** | **not looked at** | `DiscoverPagesTest`, `DiscoverMixOwnTest` |

## Live

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Guide | live | live | live | live | live |  |
| Groups | live | **not looked at** | live | **not looked at** | live |  |
| Channel menus | live | test | **not looked at** | test | **not looked at** | `PageMenusTest` |
| Record menu | live | **not looked at** | **not looked at** | **not looked at** | **not looked at** | opened, nothing chosen |
| Multiview | blocked | blocked | blocked | blocked | blocked | needs two streams at once; the provider allows one |
| Sports | live | live | live | live | live |  |
| Game page and its menus | live | test | **not looked at** | **not looked at** | **not looked at** |  |
| Calendar | live | live | live | live | live |  |
| On Demand | test | **not looked at** | **not looked at** | **not looked at** | **not looked at** | `PageMenusTest` draws its menus |
| Recordings | **not looked at** | **not looked at** | **not looked at** | **not looked at** | **not looked at** | none on the emulators |
| Downloads | live | live | live | live | **not looked at** |  |

## Players

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Movies and shows | live | live | live | live | live |  |
| Audio panel | live | live | live | **not looked at** | **not looked at** |  |
| Subtitles panel | live | live | live | **not looked at** | **not looked at** |  |
| Sources panel | live | live | live | **not looked at** | **not looked at** |  |
| Episodes panel | live | live | live | live | **not looked at** |  |
| Chapters panel | test | **not looked at** | **not looked at** | **not looked at** | **not looked at** | `PlayerPanelsThemeTest` |
| Speed panel | test | **not looked at** | **not looked at** | **not looked at** | **not looked at** | the same |
| Pause page | live | none | none | none | none |  |
| Live TV player | live | **not looked at** | **not looked at** | **not looked at** | **not looked at** |  |
| nuTube player | live | live | **not looked at** | test | **not looked at** | `NuTubeUprightPageTest` |
| Music player | live | test | **not looked at** | **not looked at** | **not looked at** | `MusicUprightTest`, `MusicNowPlayingWideTest` |
| Small window | test | **not looked at** | **not looked at** | **not looked at** | **not looked at** | `VideoMovesTest` |

## Other areas

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| nuTube Home | live | live | live | live | live |  |
| nuTube Subscriptions | live | live | live | live | live |  |
| nuTube Shorts | **not looked at** | live | **not looked at** | **not looked at** | live |  |
| nuTube channel page | live | live | **not looked at** | **not looked at** | **not looked at** |  |
| nuTube comments | test | test | **not looked at** | test | **not looked at** |  |
| Music Home | live | live | live | live | live |  |
| Music Discover | live | live | live | live | live |  |
| Music accounts | **not looked at** | live | **not looked at** | **not looked at** | **not looked at** |  |
| Music Library, Local, Radio | test | **not looked at** | live | live | live | `MusicPagesTest`, `RadioLayoutTest` |
| Apps | live | none | live | live | live |  |
| Cameras | blocked | blocked | blocked | blocked | blocked | no camera is set up |
| Watch party | test | **not looked at** | **not looked at** | **not looked at** | **not looked at** | `WatchQueuePagesTest` |
| Play on TV | none | test | none | none | none | `MobileTvCompanionTest` |
| Phone remote | none | test | none | none | none | `MobileTvRemoteTest`; no TV was connected on purpose |

## Setup and accounts

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Welcome and setup wizard | test | test | **not looked at** | **not looked at** | **not looked at** | left alone: newell00's pages |
| Sign-in | blocked | blocked | blocked | blocked | blocked | would sign the test app out |
| Who's watching? | live | live | **not looked at** | **not looked at** | live |  |
| PIN | **not looked at** | **not looked at** | **not looked at** | **not looked at** | **not looked at** |  |
| Profile editor | **not looked at** | **not looked at** | **not looked at** | **not looked at** | **not looked at** |  |
| Sync pages | test | **not looked at** | **not looked at** | **not looked at** | **not looked at** | `SetupSyncRowsTest`, `SetupVaultDialogsTest` |

## Settings

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Watch Party | live | live | **not looked at** | live | **not looked at** |  |
| Account & Profiles | live | live | live | live | live |  |
| Appearance | live | live | live | live | live |  |
| Notifications | live | live | live | live | live |  |
| Sidebar | live | live | live | live | live |  |
| Content & Addons | live | live | live | live | live |  |
| Playback | live | live | live | live | live |  |
| Discover | live | live | live | live | live |  |
| Live TV | live | live | live | live | live |  |
| Sports | live | live | live | live | live |  |
| nuTube | live | live | live | live | live |  |
| Music | live | live | live | live | live |  |
| On Demand | live | live | live | live | live |  |
| Calendar | live | live | live | live | live |  |
| Advanced | live | live | live | live | live |  |
| About | live | live | live | live | live |  |
| Layout | live | live | live | live | live |  |
| Launcher | live | none | live | none | live |  |
| Integrations | live | live | live | live | live | with TMDB |
| VPN | blocked | blocked | blocked | blocked | blocked | hides itself from screenshots on purpose |
| Settings pop-ups | test | test | test | test | test | `dialog-*`, `menu-*` and `message-*` saved pictures |
| Settings search | live | live | **not looked at** | **not looked at** | **not looked at** |  |

## States

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Loading | live | live | **not looked at** | **not looked at** | **not looked at** |  |
| Empty | live | live | **not looked at** | **not looked at** | **not looked at** | Cloud library, Search |
| Error and no internet | **not looked at** | live | **not looked at** | **not looked at** | **not looked at** | Discover, nuTube, Search, Music, Sports |
| Very long names | test | test | test | test | test | `assertNothingCutOff` |
| One item and many | live | live | live | **not looked at** | **not looked at** | Library, playlists |
| Large text | live | live | **not looked at** | live | **not looked at** | 130% on TV and tablet, 200% on the phone |
| German | **not looked at** | live | **not looked at** | live | **not looked at** |  |
| Arabic | live | live | **not looked at** | **not looked at** | **not looked at** |  |
| Classic theme | live | **not looked at** | **not looked at** | **not looked at** | **not looked at** |  |
| Material theme | live | **not looked at** | **not looked at** | **not looked at** | **not looked at** |  |
| Glass theme | live | live | live | live | live |  |
