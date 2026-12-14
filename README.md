<div align="center">

# Nuvio Thor

**Nuvio, rebuilt for the AYN Thor's two screens.**
The top screen is your TV. The bottom screen is the remote, the guide, the keyboard and the control center.

[![Download the latest build](https://img.shields.io/badge/Download-Nuvio%20Thor%20APK-1DB954?style=for-the-badge&logo=android&logoColor=white)](https://github.com/AboutThatTho/NuvioMobile/releases/download/thor-latest/Nuvio-Thor-DualScreen.apk)
[![Latest build](https://img.shields.io/github/release/AboutThatTho/NuvioMobile?display_name=release&label=latest&style=for-the-badge)](https://github.com/AboutThatTho/NuvioMobile/releases/tag/thor-latest)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=for-the-badge)](LICENSE)

</div>

> Unofficial fan build for the AYN Thor. Built on [Nuvio + IPTV Mobile](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile), which is built on [Nuvio Mobile](https://github.com/NuvioMedia/NuvioMobile). Not affiliated with Nuvio or AYN.

## What the bottom screen does

| While you watch | When nothing is playing |
| --- | --- |
| A remote made for the Thor's buttons: play, seek, skip intro, next episode | A dashboard: clock, battery, Continue Watching, favourite channels |
| Subtitles, audio, chapters, speed and sync, without covering the picture | **Browse mode** (optional): your home rows as posters; tap one to open it on top |
| A Live TV channel list and guide, with L1 / R1 to change channel | A keyboard for Search, typed with touch or the D-pad |
| Info: cast, ratings and what's up next | **My Channels** and your **Up Next** queue |

The bottom screen dims on its own during playback and wakes on a touch or any button.

## Thor features

- **Trailer swap**: stay on a title for five seconds and its trailer plays full-screen on top, while the details and Play move to the bottom.
- **Ambilight**: the joystick rings and the bottom screen glow with the colours of the picture. **Glow everywhere** extends the glow to menus and trailers.
- **Ring effects**: the rings move through colours over an episode, breathe when you pause, and flash for Skip intro.
- **4D Rumble**: rumble scored like a 4D cinema. It reads the film's LFE (bass effects) channel, holds back during dialogue and music, and saves the hardest hits for the biggest moments.
- **My Channels**: build your own 24/7 channels from your favourite shows and movies (played in order, shuffled, or shows shuffled with episodes kept in order), with now and next on the bottom screen.
- **Up Next queue**: queue episodes and movies from the bottom screen without stopping what's playing.
- **Prefer English dub**: picks dubbed sources, switches to the English audio track and tells you why. If a source has no English audio, it can warn you, ask you, or try another source.
- **Casting**: send what you're watching to a Chromecast, Google TV or Android TV and control it from the Thor. No Google Play services needed. **Ambilight while casting** keeps the lights and rumble in sync with the TV.
- **Who's on screen** (beta): the Info tab names the cast members in the current shot, matched on the Thor itself against the cast's photos. Best on close-ups of live-action shows.
- **Game tab** for live sports: score and line score, plus down and distance, the baseball diamond, leaders and stats, the fight card with the bout on now, or the wrestling card.
- **Radio**: a tab of live radio from around the world (the free Radio Browser directory), with genres, search, favourites and the song playing. Pick an animation (Pulse, Spectrum, Aurora, Orbit or Still): it plays around the station's logo on both screens, and with Ambilight on the rings and bottom glow move with the music. L1 / R1 change station.
- **AI Upscale** (off by default): sharpens videos below 1080p on the Thor's graphics chip with Anime4K for animation and FSRCNNX for live action (libmpv player). It uses more battery: an **AI** badge shows whenever it's working, the bottom screen shows the battery it's using, and it gets lighter or turns off when the Thor is warm, the battery is low or Battery Saver is on. **Plugged in only** runs it only while charging.
- **AI English dub** (beta, free, on the Thor): hear Japanese (or any language) in English in the characters' own voices. It reads the sound up to two minutes ahead, finds each line (Silero VAD), translates it (Whisper small), tells the voices apart (3D-Speaker), copies each voice and the emotion of that line from the original (cleaned with GTCRN), speaks the English with Pocket TTS, fits it to the line's timing and loudness, and swaps it in for the original voice while keeping the music and effects. Uses the English subtitles in the file as the script when there are any. Works with ExoPlayer (mixed into its audio) and libmpv (played alongside, in step). Downloads about 615 MB of models once; uses a lot of battery; opening and ending songs stay original.
- **Private Internet Access**: Settings → Private Internet Access signs in to PIA, lists its regions by speed (or picks the fastest) and connects over WireGuard, for the whole app or streams only. The connection renews itself. Any other VPN works through Settings → VPN profiles (WireGuard or OpenVPN configs).
- **Presets**: Cinema, Night, Battery saver and Minimal set everything in one tap. **Touch lock** stops accidental taps on the bottom screen.
- **In-app updates** and Nuvio account sign-in, so your shows sync with Nuvio on your TV.

## Install

1. Download [Nuvio-Thor-DualScreen.apk](https://github.com/AboutThatTho/NuvioMobile/releases/download/thor-latest/Nuvio-Thor-DualScreen.apk) on the Thor and open it (allow installs from your browser if asked).
2. It installs as **Nuvio Thor**, alongside the regular Nuvio app.
3. Later updates install over the top: tap **Update** on the bottom-screen dashboard.

## Building

Every push to the `thor-dual-screen` branch builds the APK with GitHub Actions ([workflow](.github/workflows/thor-dual-screen.yml)) and publishes it as the `thor-latest` release.

## Credits

Built on [Nuvio + IPTV Mobile](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile) by homelessbrian, itself built on [Nuvio Mobile](https://github.com/NuvioMedia/NuvioMobile). Face detection uses Google MediaPipe's BlazeFace and face matching uses Intel's face-reidentification-retail-0095 (both Apache-2.0, see androidApp/src/main/assets/faces/NOTICE.txt). AI Upscale uses [Anime4K](https://github.com/bloc97/Anime4K) by bloc97 (MIT) and [FSRCNNX](https://github.com/igv/FSRCNN-TensorFlow) by igv (LGPL-3.0); see androidApp/src/main/assets/upscale/NOTICE.txt. PIA connections follow PIA's documented [manual-connections](https://github.com/pia-foss/manual-connections) method (MIT; its CA certificate ships in androidApp/src/main/assets/pia). AI Dub runs on [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache-2.0) with Whisper (OpenAI, MIT), Pocket TTS (Kyutai, CC-BY-4.0), Silero VAD (MIT), 3D-Speaker (Apache-2.0) and GTCRN (MIT); the models are on the `dub-models-v1` release page. Radio stations come from the community [Radio Browser](https://www.radio-browser.info) directory. Joystick light control is adapted from [command-panel](https://github.com/BrianJr03/command-panel) by BrianJr03. All GPL-3.0. The base project's own README is in [docs/UPSTREAM-README.md](docs/UPSTREAM-README.md).
