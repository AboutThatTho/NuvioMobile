# youtube/ (nuTube)

From Nuvio One (hard fork: ours now). Files and declarations: `docs/MAP.md`. The YouTube backend (InnerTube API,
the J2V8 JavaScript engine for stream signatures) is SmartTube's, pinned unchanged in
`third_party/MediaServiceCore`; our changes to it are in `mediaservicecore/<module>/ours/`. See `docs/NUTUBE_ENGINE.md`
before touching it.

- Browse: `YouTubeScreen` (parts in `YouTubeScreen<Part>.kt`: Content, Panels, Chips, Menu, Cards, Overlays; the search box is `NuTubeSearchBox.kt`, which Music uses too) + `YouTubeViewModel` (Home, tabs, channels, search; methods in `YouTubeViewModel<Part>.kt`: Browse, Rows, Menu, Items, Playback), account in `YouTubeAccountViewModel`.
- Play: the buttons over the video `ui/screens/player/PlayerNuTubeActions.kt`, `YouTubePlayerViewModel`, the side panel `YouTubePlayerPanel`, entry from elsewhere `YouTubePlaybackEntryPoint`;
  DASH manifests are served locally by `YouTubeMpdServer`; streams the TV client gives (SABR) `NuTubeSabr`, with plain streams when one fails; start-up buffering `NuTubeStartupBufferPolicy`.
- Phone: upright pages `mobile/MobileNuTubeFeed.kt` (what they list: `NuTubePhoneFeed`; channels' round pictures: `NuTubeChannelPictures`); upright player `NuTubeUpright`; the page under it `NuTubeUprightPage`; drag on the video for full screen or the small window `NuTubeFullScreenDrag`.
- Phone: your own pages (You, from your picture; the bell) `NuTubeYours`, drawn by `mobile/MobileNuTubeYou`; Like, Comments and Save under a video `NuTubeQuickActions`; the video in view previews `mobile/MobileNuTubePreviews`; Back shrinks the video (`NuTubeShrink.onBack`).
- Live: no bar or time at the live edge; behind it, Go Live (and the bar where the stream keeps over a minute): `mobile/MobileNuTubeControls`, `PlaybackTimelineState.behindLiveMs`, `PlayerRuntimeControllerLive`.
- On the video itself: hold OK or a finger for 2x, tap on to skip more, pinch to fill: `NuTubeTouch` (speed `PlayerHeldSpeed`, which never saves it).
- Play queue: `NuTubeQueue` (kept until the app closes, per profile); goes before a playlist and Autoplay's pick in `pickNext`; first row on Home with Play Queue (`withQueue`).
- Times in descriptions and comments: `NuTubeTimes`.
- A video's description over the player: `NuTubeDescriptionSheet`.
- Comments: `NuTubeComments` (one comment, both layouts); the TV reads them in `YouTubePlayerPanel`, a phone in `NuTubeCommentsSheet` (also the card under the video) (the sheet itself: `NuTubeRisingSheet`) with threads, dislikes and posting in `YouTubeCommentThreads`. Posting, a channel's introduction, its tabs and posts: the engine's `community/YouTubeCommunity` (ours).
- Channel page: `NuTubeChannelPage` (TV header, details), `mobile/MobileNuTubeChannel` (phone) and its tabs `NuTubeChannelTabs`.
- The Library tab `NuTubeLibrary` (rows from `NuTubeYours`; an upright phone draws it as the You page), in place of History and Playlists tabs; TV: the row of other videos under the player's buttons `NuTubePlayerRow`, and the page of them Down opens `NuTubeRelatedPage`; phone: sideways swipe between tabs `mobile/MobileTabSwipe`.
- Carrying on after the player closes: a TV's picture-in-picture window is the same player with its picture moved (`launcher/PlayerWindow.kt`);
  background audio, and a phone's window (picture `NuTubeWindowPicture`, `NuTubeHandoff`), hand the sound to Music's player: `NuTubeBackground`;
  a phone's screen turning off over a video does too, with its page waiting: `NuTubeScreenOff`; what follows then: `NuTubeBackground.Following`;
  the lock screen's buttons: `music/LockScreenButtons.kt`;
  both keep the video's speed (`NuTubeBackground.speed`), whatever Music's own is;
  the window itself is `launcher/PipWindow*.kt`, shared with Live TV (`livetv/ui/LiveTvPip.kt`).
- From NuvioPlusIPTV 1.2.0: the full-screen Shorts player (`ShortsPlayer`), search filters (`NuTubeSearch`), the Subscriptions page
  (`NuTubeSubscriptions`), pictures while seeking (`NuTubeSeekPictures`) and downloads (shown on the shared Downloads page).
- Captions: `YouTubeCaption*`, `YouTubeAutoCaptions`; live chat `YouTubeLiveChat` (following it, writing in it), drawn over the video by `YouTubeChatOverlay` (its menu `YouTubeChatSettings`), on an upright phone `NuTubeChatSheet`; SponsorBlock, Up Next, thumbnails.
- Colours: `NuTubeColors`. Settings: `YouTubeSettings`. Strings: `res/values/strings_youtube.xml`.
