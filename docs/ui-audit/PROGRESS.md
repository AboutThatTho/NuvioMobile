# UI audit: progress

The job is `docs/UI_AUDIT_PLAN.md`. Branch `ui-audit`, made from `1.3.0-brock` at `fee79d576c` (Dec 28).

**Now:** finished; see `REPORT.md`. The decisions are carried out and `1.3.0newell` and `1.3.0` are merged in. **Next:** the pages in "Not tested" there.

## Owner's exception to the plan

Use the usual local test app (`com.nuvio.tv.launcher.test`), not a separate audit app, so everything stays signed in, and the Nuvio
profile **Test** for anything that is needed. Never a family profile, never a real device.

## Phases

- [x] 0 Set up
- [x] 1 Checks in CI: `ui-checks.yml`
- [x] 2 List every page
- [x] 3 Find
- [x] 4 Fix
- [x] 5 Prevent
- [x] 6 Finish

## What already failed before the audit

- Full unit suite at `10448450e2`: 8,761 tests, 0 failures (Dec 28; only `docs/UI_AUDIT_PLAN.md` was added since).
- `check_hardcoded.py`: `youtube/ShortsPlayer.kt` colours 13 -> 16. Ours, from the same day; fixed (UI-001).
- `gen_map.py --check`: stale by the order of five new files. It lists a new file in another place until it is committed: run it **after** the commit.
- The other four passed.

## Setups on this computer

| Setup | How |
|---|---|
| TV | `emulator-5554`, Android TV 1080p |
| Phone upright, sideways | `emulator-5556`, 1080x2400 at 420. Sideways: `accelerometer_rotation 0`, `user_rotation 1` |
| Tablet upright, sideways | the same emulator with `wm size 1600x2560; wm density 320` (sw800dp). It has a real touchscreen, which is what the app asks for, and stays signed in |

`emulator-5558` and the two onn boxes aren't ours. Reset the phone after a tablet round: `wm size reset; wm density reset; accelerometer_rotation 1`.

## Commands

- Build: `./gradlew -q :app:assembleFullDebug -PlivetvDebugAppId=com.nuvio.tv.launcher.test -PlivetvTestBuild=true -PlivetvTestMinutes=<minutes since 2026>`;
  it needs the four `NUVIO_RELEASE_*` variables (`keystore/livetv-fork.jks`). Tests take the same `-P` flags. Install with `adb install -r` only.
- Pictures: `build/ui-audit/cap.py <setup> <name>`, `sheet.py`, `nav.py` (not in git: pictures can show account details).

## At the end (Dec 28)

- Full unit suite: 8,828 tests, 0 failures. After it only a background (UI-062) and the place of two colours changed.
- An emulator that has been up for a day gets slow and films don't start: cold boot it (`emu kill`, then `emulator -avd <name> -port <port> -no-snapshot-load`). Sign-ins stay.
- Findings go up to UI-074, decisions to D-16.
- After the merges the changed pages were looked at again on all five setups. Full unit suite then: 8,946 tests, 0 failures.
- The rest of the pages, later on Dec 28: findings go up to UI-103. Full unit suite then: 8,987 tests, 0 failures.
- `monkey` turns free rotation back on: a script that starts the app sideways has to turn it again after the start.
- On Demand, Dec 29, with the fake provider (`scripts/fake_on_demand.py`): TV in Modern, Classic and Grid, phone and tablet both ways, text at 2.0, German and Arabic, the three themes, and a provider that fails or has expired. Findings go up to UI-134.
