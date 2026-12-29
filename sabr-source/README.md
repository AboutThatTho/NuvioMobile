# SABR source

Plays YouTube's SABR streams (its own protocol, which the TV client answers with) in Media3. nuTube uses it through
`youtube/NuTubeSabr.kt`; how the two fit together is in `docs/NUTUBE_ENGINE.md`.

## Where it comes from

The `sabr` module of [SmartTube](https://github.com/yuliskov/SmartTube/tree/553d5f0/exoplayer-amzn-2.10.6/library/sabr) by yuliskov and
contributors, commit `553d5f0`, with its tests. SmartTube is under the MIT licence (`LICENSE-SmartTube`). The module is built like, and in
places from, the DASH module of Google's ExoPlayer, which is under the Apache License 2.0 (`LICENSE-ExoPlayer`).

Changed here on 28 December 2026:

- moved from ExoPlayer 2.10.6 to the app's Media3 1.8.0, package `com.nuvio.sabr`;
- `DefaultSabrChunkSource` rewritten for Media3's `ChunkSource`; the quality can change while playing;
- the MP4 and Matroska extractors are Media3's own, behind adapters (`parser/adapter`);
- live streams left out: they play by HLS or DASH;
- `SabrErrors` tells a refused stream from a passing fault, so the app can go on with plain streams.

The files under `src/main/proto` describe YouTube's messages, as SmartTube has them.
