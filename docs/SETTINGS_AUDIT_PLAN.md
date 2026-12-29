# Settings audit and clean-up plan

A job for an AI coding agent: find settings that can be removed, combined, moved or renamed, let the owner choose, then make the changes without
anyone losing how their app is set up. The prompts are in section 9. Delete this file when the job is finished and the owner agrees.

## 1. Goal and limits

Fewer rows, each in the place people would look for it, each with a name that says what it does.

It runs in two parts, with a stop between them:

- **Part A, audit:** list every setting and write a proposal. No app code changes.
- **Part B, changes:** make only the changes the owner approved.

Removing or combining settings is a product choice, and it can't be undone for people who relied on them. So nothing in Part B starts without a yes in `DECISIONS.md`.

**Done means:**

1. Every setting has a line in the inventory, with a verdict and a reason.
2. Every approved change is made, tested and seen on a TV and a phone layout.
3. An update, a restored old backup, and a sync from a device on the older version each leave the app behaving as before, or as the owner approved.
4. The report gives the number of rows and pages before and after, and what wasn't tested.

**Not part of the job:** new features, redesigning the Settings pages, changing defaults unless approved, or cleaning up code that no approved change touches.

## 2. How settings work here

Checked on `1.3.0-brock` at `56a8c2d4d`. If the code disagrees, trust the code and correct this section.

**Read first:** `CLAUDE.md`, `docs/INDEX.md`, `docs/THEME.md`, `docs/essential-mode.md`, and the `CLAUDE.md` of a package before changing it.

Paths below start at `app/src/main/java/com/nuvio/tv/`.

| What | Where |
|---|---|
| Pages in the Settings list, and their groups | `ui/screens/settings/SettingsCatalog.kt` |
| Which screen each page shows | `ui/screens/settings/SettingsDetailPane.kt` |
| Playback and Layout sections | `PlaybackSection`, `LayoutSection` in the same folder |
| Live TV and On Demand rows | `ui/screens/settings/LiveTvSettingsContent.kt` (`LiveTvPage` is in `LiveTvSettingsParts.kt`) |
| Settings search: about 330 rows, **not every setting** | `ui/screens/settings/SettingsSearchCatalogue.kt` |
| Stored values that sync and are backed up: about 580 | `settings/sharing/SharingCatalog.kt`, `SharingStrings.kt`, and `MediaSharing.kt` for Music |
| Stored values kept but not shown | `hiddenKeys` in `settings/sharing/SharingOrder.kt` |
| Live TV stored values and sync groups | `livetv/data/LiveTvPreferences*.kt`, `livetv/sync/SyncParts.kt` |
| Other stored values | `data/local/*DataStore.kt`, and separate `getSharedPreferences` files |

**Traps:**

- **A stored value nothing reads is not a visible setting.** The keys in `hiddenKeys` are kept on purpose so old backups still restore. Some, such as `guide_size` and
  `compact_rows`, still supply a newer setting's starting value. Leave them alone.
- A setting can be shown in several places: Settings, the Live TV gear panel, the player, the setup wizard, Playback's TV Setup, and pages opened from a phone.
- Two rows can be the same stored value under different names. Two with the same name can be different values. Compare the stored keys, not the words.
- Many rows show only in some cases: phone or TV, Essential or Advanced mode, Android version, player engine, or another setting being on.
- Devices with different app versions sync with each other. An older version still reads and writes the old key.
- `LiveTvSettingsContent.kt` is over 1,500 lines and may not grow.
- There is no data on which settings people use. Never claim a setting is rarely used. Say why it isn't needed.

## 3. Starting points

A first pass through the code, not the whole audit. Check each one again before proposing it.

### Confirmed in the code

| # | What was found | Suggested change |
|---|---|---|
| S-01 | **Two separate 12/24-hour clock settings.** `LauncherClockFormat` (Automatic, 12, 24) covers Home, the gear panel and the screensaver. Live TV's 24-Hour Clock switch covers Live TV, Sports' Home card and reminders. They can disagree | One setting for the whole app, in Appearance, with Automatic |
| S-02 | **DNS is under Live TV but isn't only for Live TV.** The movie player and On Demand use it too (`PlayerPlaybackNetworking.kt`, `ForkDns`) | Move to a network section; the description says what it covers |
| S-03 | **Frame rate and resolution matching are set twice**, in Playback and in Live TV, with the same three choices | One setting, or Live TV gets "Same as Movies & Shows". Owner decision: some people want them different |
| S-04 | **Settings for On Demand titles sit under Live TV** (Play From On Demand First, On Demand in Streams, On Demand Tab Position, Let Auto-Play Pick On Demand), though On Demand has its own page | Move to On Demand |
| S-05 | The last three rows in S-04 only apply when Play From On Demand First is off, and between them say one thing: how On Demand's copy joins the sources | One choice, once every existing combination has a place |
| S-06 | **The same Channel Order row is in Live TV and in Sports**, and both open the same setting. Live TV also has a different setting with the same name, for sorting groups | Rename one, such as "Backup Order". Owner decision: keep the Sports shortcut or not |
| S-07 | **Two different settings are called Interface Size**: one for Home, one for Live TV and Sports | Names that say where they apply, or one setting. Owner decision |
| S-08 | **Remember Last Profile is under Advanced**, away from the two Return to Profile Picker rows that depend on it in Account & Profiles | Move to Account & Profiles |
| S-09 | **None of the Advanced page's own rows are in Settings search** | Add them |
| S-10 | About ten switches each show or hide one part of Live TV's info panel (title, time, category, description and so on) | One row that opens a pop-up with ticks. Same stored values, so nothing is lost. Ambient Mode's "Artwork From" was done this way |

### To look into

- **Opening Live TV:** Open Live TV On, Open Live TV on Tab, Play Last Channel in the Preview, Start in Full Screen, OK Opens Full Screen.
- **Live TV on Home:** Keep Live TV Playing on Home, Preview Channels on Home, Mute the Home Preview, Home Preview Timeout.
- **Channel rows in the guide:** names, two-line names, numbers, logos, Detailed Rows, badges. Can they be a tick list, as in S-10?
- **Live TV buffering:** Buffer Size and Adaptive Live TV Buffer. Do they work against each other?
- **Picking a source:** Best Match, Load Before Play, Auto Stream Selection, Reuse Last Link, Fallback to Next Matching Source, Switch Sources That Keep Stopping, Auto-switch Engine.
- **Next episode:** Prefer Binge Group, Reuse Binge Group, Fallback When Binge Group Fails, Preload Next Episode Sources, Next Episode Threshold.
- **Side menu:** Line Above Live TV and Line Above nuTube.
- **Trailers:** settings for highlighted posters and for title pages are in two Layout sections.
- **Launcher page:** Now Playing, Continue Music After a Video, Sports Scores on Home. Do they belong with Home, Music and Sports?
- **Music's Sleep Timer** says it pauses other apps too.
- **Similar names in different areas:** Skip Silence (Playback, Music), autoplay (Playback, Sports, Music, nuTube), Continue Watching (Home, nuTube), Hide Non-English Titles and Discover's Leave Out Languages.
- **Expert video and audio rows** (Dolby Vision conversion, HDR10+, FFmpeg, MPV). Often needed for one device, so consider moving them together before removing any.
- **Technical names** most people won't know: RGB565, Hi10P G-NEXT, Binge Group, L5, libass.

The first pass found no visible row that clearly does nothing. Check this properly in phase A2.

## 4. Verdicts

Give every setting exactly one:

| Verdict | When |
|---|---|
| **Keep** | It does one clear thing, in the right place, with a clear name |
| **Rename** | The name or description misleads, or another setting has the same name |
| **Move** | People would look for it elsewhere, or it affects more than the page it's on |
| **Group** | Several switches are parts of one choice: one row opens them all. **Stored values stay the same** |
| **Merge** | Two settings control the same behaviour, or their combinations don't all make sense. Needs moving stored values over |
| **Automatic** | The app can always tell the right answer itself |
| **Remove** | It does nothing, or no longer matters. Say what happens to people who changed it |

**Pick the gentlest that solves the problem,** in this order: Rename, Move, Group, Merge, Automatic, Remove.

**Don't merge just because two names look alike.** Keep them apart when people have a good reason to want different values, when one belongs to a profile and the other to a device, or when one syncs and
the other must not. Never propose removing a setting only because it is technical: it may be the one thing that makes someone's TV work.

**A setting is in the right place when** it is on the page of the thing it changes. If it affects several areas, it is on a general page. One used only while watching may also be in the player. A shortcut in a
second place is fine if it is the same stored value and has the same name.

## 5. Working files

Under `docs/settings-audit/`:

- `PROGRESS.md`: phase, last thing done, next step, commands that work on this computer, anything blocked.
- `INVENTORY.md`: one line per setting, with these columns: ID, page and section, name, stored key and owner, choices and default, profile or device, synced, shown when, other places it appears, where the code reads it, verdict.
- `PROPOSAL.md`: what the owner reads. Written in plain words, no code.
- `DECISIONS.md`: every proposed change with the recommendation and an empty **Owner:** line. Only the owner's own words fill it in.
- `REPORT.md`: written at the end.

## 6. Part A: audit

Work on a branch `settings-audit` from the newest version branch. Change nothing outside `docs/settings-audit/`.

### A1. Inventory

1. Go through every page in `SettingsCatalog.kt` and read the code that draws it. Don't build the list from the search catalogue, because it is incomplete.
2. Add settings shown elsewhere: gear panels, the player, Home row menus, setup wizard, side menu, phone pages, nuTube, Music, Cameras, Calendar, Sports.
3. Compare the list with `SharingCatalog.kt`, `MediaSharing.kt` and the stored keys. Explain each one that is on one side only.
4. Leave out buttons that only do something, such as Clear Cache, unless they are in the wrong place.

### A2. Check what each one does

For each setting find the code that **reads** it and acts on it. The Settings page, storage, sync and backup don't count. Record:

- settings nothing acts on, after a second search by the stored key name and through any helper property
- settings that only work with another one on, and whether the page shows that
- pairs that change the same code
- combinations that contradict each other or do nothing

### A3. Compare and judge

Look at the settings by what they do, not by page: clocks, sizes, buffering, autoplay, languages, sound, frame rate, previews, channel sorting, Home rows, notifications, storage. Give each a verdict.
Then look at every page as someone new to the app: too many rows, odd order, names that need explaining.

If an emulator is available, open every page on a TV and a phone and take pictures for the proposal. Otherwise say that it was done from the code only.

### A4. Proposal, then stop

`PROPOSAL.md` holds:

1. Rows and pages now, and after, if everything is approved.
2. A table of changes, best value first: what changes, why, who would notice, risk (low, medium, high), recommendation.
3. For each merge: every combination of the old values and what it becomes. Mark any that would change how someone's app behaves.
4. The new list of pages and rows, so the owner can see the result as a whole.
5. What was considered and left alone, with the reason.

Copy the changes into `DECISIONS.md`. Commit, then **stop and ask the owner to decide.**

## 7. Part B: make the approved changes

Start only when the owner has answered in `DECISIONS.md` or in chat. Write chat answers into the file in their words. A line with no answer is a no.

Order: names, moves, groups, merges, removals. One change per commit, so each can be undone alone.

### Every change

- Update the row, `SettingsSearchCatalogue.kt`, and every other place that shows or names the setting, including `guide/`, `docs/INDEX.md` and texts such as "Turn on X in Settings › Y".
- Searching for the **old name** should still find it for people used to it. Check how search handles extra words before adding anything.
- Follow `docs/THEME.md` and `CLAUDE.md`: Title Case names, text in string resources, shared rows and dialogs, nothing cut off.
- Text: change every language when the meaning changes. Don't leave an old translation that is now wrong. Remove strings nothing uses.
- Check Essential and Advanced mode, TV, phone and tablet, and that the highlight goes somewhere sensible when a row disappears.
- Add a line to `docs/CHANGELOG.md` that says where the setting went.

### Moves, names and groups

Keep the stored key, default, profile or device scope, and sync as they are. If one of those has to change, it is a merge.

### Merges and removals

1. Write tests first: every combination of old values, including never set, gives the result in the approved table.
2. Move the old values over once. If the new value is already set, never overwrite it. Follow a migration that already exists in the same storage class.
3. Keep the old key readable for old backups and older devices. Mark it as old, and add it to `hiddenKeys`.
4. Decide what happens when an older device syncs its old value **after** the move, and test it. It must not undo a newer choice or flip back and forth.
5. List the new value in `SharingCatalog.kt` and `SharingStrings.kt`, plus `SyncParts.kt` for Live TV. Two values with different scope (profile and device) can't be merged without the owner's approval of the new scope.
6. Remove the old row, its dialog and code nothing else uses.
7. Update `TvSetupSection.kt`, the setup wizard and the backup code if they set the old value.

### Test it

- For each change: its own tests, the tests of that package, and `com.nuvio.tv.settings.sharing.*`.
- `SettingsCatalogTest`, `SettingsStructureTest` and `MainSettingsSearchTest` describe the present layout. Change them only for an approved change, and say so in the commit.
- All the scripts and page tests in `.github/workflows/ui-checks.yml`. Never raise a baseline or loosen a test to get green. Run the full unit suite once at the end.
- On an emulator, with the audit app ID so the real app isn't replaced:
  1. Install the old version, change the settings involved, and save a backup.
  2. Install the new version over it, and check the behaviour, not only the row.
  3. Restore the old backup into the new version, and check again.
- Test syncing between an old and a new version if two test devices can be signed in. Otherwise cover it with a unit test and say it wasn't seen for real.

Build with the same ID for both versions: `./gradlew :app:assembleFullDebug -q -PdevAbi=arm64-v8a -PlivetvDebugAppId=com.nuvio.tv.launcher.audit`

## 8. Stop it growing back

Do this at the end of Part B:

1. **A test that every setting row can be found in Settings search,** with a list of exceptions that may only shrink. S-09 shows why.
2. **A test that no two settings share a name** unless they are the same stored value or are on a short approved list.
3. **A short rule in `CLAUDE.md`:** before adding a setting, search for one that covers it; ask whether the app can decide by itself; put it on the page of what it changes; a part of an existing choice goes in that choice's pop-up.
4. **The list of pages and what belongs on each** in `docs/`, one line per page, linked from `docs/INDEX.md`.

Prove each test works: make the mistake on purpose, see it fail, undo it, see it pass.

## 9. The prompts

### Part A: the audit

```
Carry out Part A of docs/SETTINGS_AUDIT_PLAN.md. Read it, then CLAUDE.md and the files it tells you to read, before doing anything else.

Your job is to audit every setting in this Android app and propose which to remove, combine, move or rename, so there are fewer settings and each is where people would look for it.

If docs/settings-audit/PROGRESS.md exists, continue from where it stops.

- Don't change any app code. Write only in docs/settings-audit/.
- Section 3 is a starting point, not the answer. Check those findings again and look at every page yourself.
- Judge settings by the code that uses them, not by their names.
- Stored values in hiddenKeys are kept on purpose. Don't propose deleting them.
- Prefer moving, renaming or grouping over removing. Say who would notice each change.
- Don't guess how often a setting is used. There is no data on it.
- Work on a settings-audit branch. You may commit to it and push it. Don't push any other branch, open a pull request, merge, tag or release.

Stop when PROPOSAL.md and DECISIONS.md are ready. Then give me a short summary: how many settings there are, how many there would be, your ten best changes, and the ones where you need my opinion.
```

### Part B: the changes

Answer the questions in `DECISIONS.md` first, or tell the agent your answers, then:

```
Carry out Part B of docs/SETTINGS_AUDIT_PLAN.md, on the settings-audit branch. Read the plan, CLAUDE.md, and docs/settings-audit/PROGRESS.md, PROPOSAL.md and DECISIONS.md first.

- Make only the changes I approved in DECISIONS.md. No answer means no.
- Nobody may lose how their app is set up: not after an update, a restored old backup, or a sync with a device on the older version. Test each merge for every combination of old values.
- If a change turns out to behave differently from what I approved, leave it out, write down why, and go on with the next one.
- One change per commit. Don't loosen tests or raise baselines to get green.
- Use only emulators, never a real device, and the separate audit app ID.
- You may commit to and push the settings-audit branch. Don't push any other branch, open a pull request, merge, tag or release.
- Finish with section 8.

Stop when every approved change is done or has a reason it isn't. Then give me a short summary: settings before and after, what changed, what you left out, and what you couldn't test.
```

### If it stops early

```
Continue docs/SETTINGS_AUDIT_PLAN.md from docs/settings-audit/PROGRESS.md. The same rules apply. Check git status and the last few commits first, then do the next unfinished step of the part you were on.
```
