# Performance

Nuvio One ships with a baseline profile, so Android precompiles the hot code paths when the app is installed or updated. This is the same mechanism the Play Store uses and it needs no setup from the user.

## Performance Mode

Settings › Advanced › Performance Mode: Automatic (default), On or Off. It belongs to the device and isn't synced. Automatic is on for boxes with 2 GB of RAM or less, and turns itself on when Home keeps stuttering: a quarter of the frames late in four windows of 240 in a row. That is remembered until the app is updated. The user's own settings are passed over while it is on, never changed. Three switches in Settings › Layout show as off while the mode holds them back: Expand Focused Poster, Autoplay Trailer and the side menu's blur. Turning one on there makes it work on this device anyway, until it is turned off or Performance Mode is chosen again (`PerformanceMode.kept`).

| What | While it is on |
|---|---|
| Effects | No side menu, stream list, Live TV panel or Glass theme blur, no expanding posters, no trailers on Home, no carousel motion, still loading placeholders |
| Home rows | 2 catalog rows loaded first instead of 4, 1 row ahead instead of 2; Modern rows start with 30 titles and open 30 more at their end (settled when Home is created) |
| Backdrops | Loaded as if the screen were 960 px wide |
| Live TV and Sports updates | Wait until the remote has been still for 5 seconds, at most a minute each time; what you ask for yourself never waits |

For every device: 2 GB boxes count as small whatever heap Android gives the app (2 picture decodes at once, a smaller guide in memory, a smaller trailer buffer, nuTube previews off unless chosen), only one picture is decoded at a time while an arrow is held or tapped quickly, and Modern Home's shade is painted once. Playback buffers still follow `MemoryBudget`.

## Work in the background

The launcher runs for days, so every timer and every remembered answer counts.

- A loop waits on `BackgroundWork.awaitIdle()` each round: not during a movie, nor a channel playing full screen (`BackgroundWork.holdWhileWatching`: ten minutes' break every three hours), nor behind another app. `LauncherInFront.await()` alone still runs during Nuvio's own movies. Work that only matters to someone looking waits on `LauncherInFront.onScreen` too, which keeps it out of standby.
- A job that uses the network or storage runs in its turn: `BackgroundJobs.run(name, need) { }` (`core/runtime/BackgroundJobs.kt`). One at a time, the most needed first (`JobNeed`), each with a time limit after which the others go on and the report names it. It waits for movies by itself. Never for something a person is waiting on, a recording or a reminder.
- Requests are built from `SharedHttp.builder()`, not `OkHttpClient.Builder()`: connections and threads are shared, and each client keeps its own queue. The players, the VPN, pictures and plugins stay apart.
- Code that isn't ours (scraper add-ons) runs on `onExtensionThreads`, never on `Dispatchers.IO`: one add-on asking 100 sites took every shared thread.
- When memory has grown a lot, `StandbyRestart` starts the app afresh in standby. Work that would be lost by that needs a foreground service or a line in its `inUse`.
- A page that's off in Settings > Sidebar stops only the work nothing else uses (`livetv/data/PagesInUse.kt`); in doubt, the work goes on. Rows added to Home stay (only Live TV and On Demand switched off take theirs), and what is set by hand (recordings, reminders, Calendar plans, followed teams) still runs. Ask `SportsSettings.inUse`, not `showInSidebar`, before stopping anything of Sports.
- Follow a flow instead of asking every few seconds, and stop when there is nothing to do.
- A map kept for the life of the app is a `boundedCache`.
- Settings are read on `settingsThreads` and pictures on their own threads, so work stuck on `Dispatchers.IO` can't hold them up.

## What ships with the app

| Piece | What it does |
|---|---|
| `app/src/main/baseline-prof.txt` | ART profile rules for the Home screen, navigation, the player, settings, nuTube, Music, Live TV and Media3 playback. |
| `app/src/main/generated/baselineProfiles/startup-prof.txt` | The launch path, precompiled at install. |
| `androidx.profileinstaller` | Installs the profile into ART after the APK is installed. |
| `assets/updater_dm/*.dm` | The in-app updater passes the profile to the package installer, so an update keeps the compiled state. |

The compiled profile is stored in the APK as `assets/dexopt/baseline.prof` and `baseline.profm`. The platform limit for the compiled profile is 1.5 MB; the current build is about 60 KB, so the profile stays well inside it.

## What the profile covers

- The upstream journeys: Home, fast scroll, detail, player, settings and library.
- nuTube (`com.nuvio.tv.youtube`), Music (`com.nuvio.tv.music`), Live TV (`com.nuvio.tv.livetv`) and the shared player (`com.nuvio.tv.core.player`).
- The Music engine (`com.music.bitchord`) and the YouTube engine (`com.liskovsoft.youtubeapi`, `mediaserviceinterfaces`, `sharedutils`, `googlecommon`).
- The shared Compose components, the sync layer and the Media3 ExoPlayer, common, datasource, TS and MP4 extractor packages used by Live TV, nuTube and Music.

## Optional: full AOT compilation

The baseline profile compiles the methods that are listed in it. A full `speed` compilation compiles every method in the APK. It is stronger, but it only affects the device where it runs and has to be repeated after every update.

If you sideload the APK and want that extra step:

```sh
# macOS / Linux
scripts/adb-speed-compile.sh com.nuvio.tv.launcher

# Windows PowerShell
.\scripts\adb-speed-compile.ps1 -Package com.nuvio.tv.launcher
```

Or run the commands directly:

```sh
adb shell cmd package compile -m speed -f com.nuvio.tv.launcher

# Older devices:
adb shell pm compile -m speed -f com.nuvio.tv.launcher
```

Use `com.nuvio.tv.launcher.test` for a test build or `com.nuvio.livetv` for a debug build.

## Verify the compiled state

```sh
adb shell dumpsys package dexopt | grep -A 1 com.nuvio.tv.launcher
```

The entry should say `status=speed` after a full compile, or `status=speed-profile` after an install that used the baseline profile.

## Why the app cannot run this itself

`pm compile` is a shell/root command. A normal app cannot request a full compilation of its own package on a stock TV, and running shell commands from the app would be blocked. The baseline profile is the part that can be shipped by default; the ADB command is the manual extra step for users who want it.

## Measuring a change

The repository has a macrobenchmark gate:

```sh
scripts/perf_baseline.sh metrics
```

It compares every journey with the baseline profile applied and without compilation, and writes the summary to `baselineprofile/build/outputs/perf-metrics.md`. See `baselineprofile/README.md` for the device requirements.
