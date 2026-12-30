<div align="center">

<img src="assets/readme/0-banner.png" alt="Nuvio Launcher: Everything Nuvio. Right at Home." width="880" />

Smart streaming, Live TV, Sports, YouTube and Music plus all your apps, in one place from the moment your TV wakes up. For Google TV, Android TV and Fire TV.

[![Latest release](https://img.shields.io/github/v/release/Br0ck25/NuvioTVLauncher?label=latest%20release&style=for-the-badge)](https://github.com/Br0ck25/NuvioTVLauncher/releases/latest)
[![Latest beta](https://img.shields.io/github/v/release/Br0ck25/NuvioTVLauncher?include_prereleases&label=latest%20beta&style=for-the-badge&color=orange)](https://github.com/Br0ck25/NuvioTVLauncher/releases)
[![Downloads](https://img.shields.io/github/downloads/Br0ck25/NuvioTVLauncher/total?style=for-the-badge)](https://github.com/Br0ck25/NuvioTVLauncher/releases)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=for-the-badge)](LICENSE)
[![Support on Ko-fi](https://img.shields.io/badge/support-Ko--fi-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/nuviotvlauncher)
[![Based on Nuvio + IPTV](https://img.shields.io/badge/based%20on-Nuvio%20%2B%20IPTV-8A2BE2?style=for-the-badge)](https://github.com/homelessbrian/NuvioPlusIPTV)

[Install](#install) · [What you get](#what-you-get) · [Guides](#guides) · [Releases](https://github.com/Br0ck25/NuvioTVLauncher/releases/latest) · [Betas](https://github.com/Br0ck25/NuvioTVLauncher/releases) · [Report a bug](#reporting-bugs-and-requesting-features) · [Support](#support-the-project)

<img src="assets/readme/1-home.jpg" alt="Nuvio Launcher: Home with Continue Watching, your apps, Now Playing, clock and weather" width="880" />

</div>

Nuvio Launcher is an Android TV home screen built on [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV), with the best of [Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One) and features inspired by [Nuvio Arc](https://github.com/ysosrs123/NuvioTV-Fork)  on top. Simply scan the QR code, sign into your Nuvio account and let Launcher set itself up as your new home screen. It installs next to the official Nuvio app, so you can try it without giving anything up.

It's a media player. It doesn't host, provide or link to any content, and it ships with no channels, playlists or sources. Use sources you own or are allowed to access. It uses Trakt but is not endorsed or certified by Trakt (see the [privacy page](PRIVACY.md)).

---

## Install

1. Open the **[latest release](https://github.com/Br0ck25/NuvioTVLauncher/releases/latest)**.
2. Download the APK for your device:

   | Device | APK |
   |---|---|
   | Most Google TV / Android TV devices | `arm64-v8a` |
   | Fire TV (all models), older or budget boxes | `armeabi-v7a` |
   | Not sure (works everywhere) | `universal` |

3. Install it with a file manager or **Downloader** (by AFTVnews), allowing installs from unknown sources when asked.
4. Open **Nuvio Launcher**. A short setup makes it your Home screen. Installing doesn't do that by itself.

**With Downloader, no computer needed:** install **Downloader** by AFTVnews on your TV, enter the code **`2057622`** and select **Go**. It always downloads the newest stable release.

**Fire TV:** use the newest beta from the [releases page](https://github.com/Br0ck25/NuvioTVLauncher/releases) (marked **Pre-release**, `armeabi-v7a`) until the next stable release. The stable 1.2.5 can't set up the Home button from the TV on newer Fire OS versions.

Needs **Android 7.0 or newer** (Fire OS 6 or later). It has its own app ID, so it installs **alongside** the official Nuvio app and Nuvio + IPTV. Updates appear **inside the app** (Settings → About). Beta builds are marked **Pre-release** on the [releases page](https://github.com/Br0ck25/NuvioTVLauncher/releases) and are only offered to people who choose the beta channel.

More detail, including troubleshooting for making it your Home app and the manual ADB fallback: **[Install and set up](guide/setup.md)**.

---

## What you get

### Turn on your TV. You're in Nuvio.

Smart streaming, Live TV, Sports, YouTube, Music and all your apps in one place. Pin apps to the side menu, show them on Home in any shape, and get Now Playing, sports updates, and Google TV smart features like google home control right from your Nuvio home page.

### Press Play. It just plays.

• Stream auto-selection for **Best Quality**,  with built-in **compatibility checks** picks the right stream for your device and internet connection, so you get the **best link**, in the best quality, at the best speed, every time.

• Stop waiting for streams to start. **Best Match** has your best result preloaded and ready by the time you press Play.


<div align="center"><img src="assets/readme/2-streaming.jpg" alt="Streaming: the best source is found before you press Play" width="880" /></div>

### Scan once. It's all done for you.

Point your phone at the code on your TV. Nuvio becomes your Home button, notifications switch on and you're signed in. It even checks what your TV can play and how fast your internet is. No PC, no ADB.

<div align="center"><img src="assets/readme/3-setup.jpg" alt="Setup: scan one code and everything is done for you" width="880" /></div>

### Everything at a glance, right up top

Music, apps and nuTube keep playing in the background and show up top with Now Playing. Your teams' live scores, goal alerts and quick access to your teams' games always a glance away.

<div align="center"><img src="assets/readme/4-top-bar.gif" alt="The top bar: Now Playing, live scores, goal alerts, clock and weather" width="880" /></div>

### And there's more

<div align="center"><img src="assets/readme/5-more.jpg" alt="Everything else new in 1.2.5" width="880" /></div>

---

## Guides

| | |
|---|---|
| **[Install and set up](guide/setup.md)** | Making it your Home screen, the phone-driven setup, the ADB fallback |
| **[Live TV](guide/live-tv.md)** | The TV guide, overlay mode, recordings, On Demand, channel management |
| **[Sports](guide/sports.md)** | Your teams, tables, 200+ leagues, game panels, reminders |
| **[Calendar](guide/calendar.md)** | Episodes, games and recordings in one place |
| **[nuTube and Music](guide/nutube-music.md)** | YouTube and music, built in |
| **[Sync and profiles](guide/sync-profiles.md)** | What follows you from TV to TV, and what each profile keeps |
| **[Remote controls](guide/controls.md)** | Every button for the guide, full screen, Sports, Calendar and more |
| **[FAQ](guide/faq.md)** | Common questions |

---

## Reporting bugs and requesting features

Please search [existing issues](https://github.com/Br0ck25/NuvioTVLauncher/issues) first.

| I want to... | Link |
|---|---|
| **Report something that isn't working** | [Report a bug](https://github.com/Br0ck25/NuvioTVLauncher/issues/new?template=live_tv_bug.yml) |
| **Request a new feature** | [Request a feature](https://github.com/Br0ck25/NuvioTVLauncher/issues/new?template=live_tv_feature.yml) |
| **Suggest a look or layout improvement** | [Suggest a UI / UX improvement](https://github.com/Br0ck25/NuvioTVLauncher/issues/new?template=live_tv_ui.yml) |

**If the app crashes,** scan the QR code on the crash screen with your phone and paste the text into your report. **If something doesn't load** (a playlist, the guide or catch-up), open **Settings → Live TV → Help → Start-Up Report** and include it. Usernames and passwords are hidden in it. Problems with Nuvio's movies, shows, addons or accounts that also happen in the official app belong with [Nuvio](https://github.com/NuvioMedia/NuvioTV/issues).

---

## Support the project

Nuvio Launcher: [Ko-fi](https://ko-fi.com/nuviotvlauncher). The app it is built on, Nuvio + IPTV, is made by homelessbrian: [Nuvio + IPTV on Ko-fi](https://ko-fi.com/homelessbrian).

## Credits

Built on **[Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV)** by homelessbrian, which is built on **[Nuvio](https://github.com/NuvioMedia/NuvioTV)** by the NuvioMedia team. Music comes from **[Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One)** by zoga2o3, the launcher's base until 1.2.5. Live TV, Sports and sync come from Nuvio + IPTV. Smart source picking (Play best, finding the best source as you open a title) and the compatibility check were developed with inspiration from **[Nuvio Arc](https://github.com/ysosrs123/NuvioTV-Fork)** by ysosrs123. Everyone else who made this possible is in **[Credits](guide/credits.md)**.

Nuvio Launcher is an unofficial fork and is not affiliated with or endorsed by Nuvio + IPTV (homelessbrian), Nuvio One, Nuvio Arc, NuvioMedia, SmartTube, SponsorBlock, DeArrow, TiviMate, Google or YouTube.

## Legal

This app is a client-side player. It does not host, store or distribute any media. Only use sources you own or are authorized to access. Licensed under the **GNU General Public License v3.0**, like Nuvio + IPTV and Nuvio. See [LICENSE](LICENSE).

<sub>Maintainers: how releases are built is in [Releasing](guide/releasing.md).</sub>

<sub>Previous README (1.2.5, Nuvio One base): [archived copy](guide/archive/README-1.2.5-nuvio-one.md).</sub>
