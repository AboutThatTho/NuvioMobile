# UI audit: coverage

Written by hand after looking. *live*: opened on an emulator and its picture looked at. *test*: not opened, but a page test draws it and
that picture was looked at or its layout is checked. *none*: that setup has no such page. *blocked*: can't be opened here (why is in the note).
**not looked at** is still to do.

In all: 388 live, 32 test, 47 none, 52 blocked, 6 not looked at.

## Frame of the app

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Side menu, open | live | none | live | none | live |  |
| Side menu, collapsed style | live | none | none | none | none | a phone has one style |
| The menu's round button | none | none | live | none | live |  |
| Home's top bar | live | live | live | live | live |  |
| Gear panel | live | none | live | none | live | an upright tablet has the More sheet |
| Notifications | live | none | live | none | live | the list on the TV, elsewhere only the page that asks for access; an upright phone or tablet has no bell |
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
| Library filter menus | live | live | live | test | live |  |
| Title page | live | live | live | live | live |  |
| Episodes | live | live | live | test | live | `episodes-*` saved pictures on all five |
| Episode menu | live | test | test | test | test | the shared menu, drawn on all five |
| Sources | live | live | live | live | live | `StreamListFilterMenuTest` |
| Person | blocked | blocked | blocked | blocked | blocked | the test build has no TMDB key |
| Studio | blocked | blocked | blocked | blocked | blocked | the same |
| See All | live | live | live | live | live |  |
| Collections | live | live | live | live | live | empty: none made |
| Collection editor | live | live | live | live | live | left without saving |
| Discover | live | live | live | live | live |  |
| Discover, Channels | test | live | live | live | live | `DiscoverPagesTest` |
| Discover: ask, taste, mixes | live | test | live | live | live | Ask isn't offered on the phone emulator |

## Live

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Guide | live | live | live | live | live |  |
| Groups | live | live | live | live | live |  |
| Channel menus | live | live | live | test | live | `PageMenusTest` |
| Record menu | live | **not looked at** | live | **not looked at** | **not looked at** | opened, nothing chosen |
| Multiview | blocked | blocked | blocked | blocked | blocked | needs two streams at once; the provider allows one |
| Sports | live | live | live | live | live |  |
| Game page and its menus | live | test | live | live | live |  |
| Calendar | live | live | live | live | live |  |
| On Demand | test | blocked | blocked | blocked | blocked | the provider in Test has nothing on demand; `PageMenusTest` draws its menus |
| Recordings | live | live | live | live | live | empty: none made |
| Downloads | live | live | live | live | live |  |

## Players

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Movies and shows | live | live | live | live | live |  |
| Audio panel | live | live | live | live | live |  |
| Subtitles panel | live | live | live | live | live |  |
| Sources panel | live | live | live | live | live |  |
| Episodes panel | live | live | live | live | live |  |
| Chapters panel | live | test | live | blocked | blocked | in nuTube; the films in Test have no chapters |
| Speed panel | live | none | live | none | live | not on an upright page, only in full screen |
| Pause page | live | none | none | none | none |  |
| Live TV player | live | live | live | live | live |  |
| nuTube player | live | live | live | live | live | `NuTubeUprightPageTest` |
| Music player | live | live | live | live | live | `MusicUprightTest`, `MusicNowPlayingWideTest` |
| Small window | live | live | live | live | live | `VideoMovesTest` |

## Other areas

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| nuTube Home | live | live | live | live | live |  |
| nuTube Subscriptions | live | live | live | live | live |  |
| nuTube Shorts | live | live | live | live | live |  |
| nuTube channel page | live | live | live | live | live |  |
| nuTube comments | live | test | live | live | live |  |
| Music Home | live | live | live | live | live |  |
| Music Discover | live | live | live | live | live |  |
| Music accounts | live | live | live | live | live |  |
| Music Library, Local, Radio | live | live | live | live | live | `MusicPagesTest`, `RadioLayoutTest` |
| Apps | live | none | live | live | live |  |
| Cameras | blocked | blocked | blocked | blocked | blocked | no camera is set up |
| Watch party | test | blocked | blocked | blocked | blocked | needs someone else in the party; `WatchQueuePagesTest` |
| Play on TV | none | test | none | none | none | `MobileTvCompanionTest` |
| Phone remote | none | test | none | none | none | `MobileTvRemoteTest`; no TV was connected on purpose |

## Setup and accounts

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Welcome and setup wizard | test | test | blocked | blocked | blocked | left alone: newell00's pages |
| Sign-in | blocked | blocked | blocked | blocked | blocked | would sign the test app out |
| Who's watching? | live | live | live | live | live |  |
| PIN | test | live | test | live | live | `ProfileEditorPagesTest` |
| Profile editor | test | live | live | live | live | `ProfileEditorPagesTest`; Create Profile only there: every profile is in use |
| Sync pages | test | blocked | blocked | blocked | blocked | not in a local build; `SetupSyncRowsTest`, `SetupVaultDialogsTest` |

## Settings

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Watch Party | live | live | live | live | live |  |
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
| Settings search | live | live | live | live | live |  |

## States

| Page | TV | Phone | Phone sideways | Tablet | Tablet sideways | Note |
|---|---|---|---|---|---|---|
| Loading | live | live | **not looked at** | **not looked at** | **not looked at** |  |
| Empty | live | live | live | live | live | Cloud library, Search, Recordings |
| Error and no internet | live | live | live | live | live | Discover, nuTube, Search, Music, Sports |
| Very long names | test | test | test | test | test | `assertNothingCutOff` |
| One item and many | live | live | live | live | live | Library, playlists |
| Large text | live | live | live | live | live | 130% on TV and tablet, 200% on the phone |
| German | live | live | live | live | live |  |
| Arabic | live | live | live | live | live |  |
| Classic theme | live | live | live | live | live |  |
| Material theme | live | live | live | live | live |  |
| Glass theme | live | live | live | live | live |  |
