package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.sports.ChannelRegions
import com.nuvio.tv.livetv.sports.League
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsScoreDelay
import com.nuvio.tv.livetv.sports.SportsAutoplay
import com.nuvio.tv.livetv.sports.SportsAutoplayMode
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.livetv.ui.LiveDialog
import com.nuvio.tv.livetv.ui.LiveFocusRow
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.MenuItem
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

private val REMIND_TIMES = listOf(0, 5, 10, 15, 30, 60)

private fun remindLabel(m: Int): String = if (m <= 0) "When it starts" else "$m minutes before"

private enum class ChannelCheckMode(val title: String, val shortLabel: String, val description: String) {
    OFF("Off", "Off", "Skip automatic checks."),
    IDLE("Auto when idle", "Idle only", "Check when no stream is open."),
    WHILE_WATCHING(
        "Auto with preview",
        "With preview",
        "Check while live video plays if that IPTV login has a spare connection."
    )
}

/** One channel-check policy and picker for Sports and grouped Live TV stations. */
@Composable
internal fun ChannelChecksSetting(repo: com.nuvio.tv.livetv.sports.SportsRepository) {
    val s by repo.settings.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val channelCheckMode = when {
        !s.autoCheckChannels -> ChannelCheckMode.OFF
        s.checkChannelsDuringPlayback -> ChannelCheckMode.WHILE_WATCHING
        else -> ChannelCheckMode.IDLE
    }
    SettingsActionRow(
        title = stringResource(R.string.sportsui_settings_channel_checks),
        subtitle = stringResource(R.string.sportsui_settings_checks_channel_availability_resolution_and_fps),
        value = channelCheckMode.shortLabel,
        leadingIcon = Icons.Default.Tune,
        onClick = { open = true }
    )
    if (open) SettingsSingleChoiceDialog(
        title = stringResource(R.string.sportsui_settings_channel_checks),
        options = ChannelCheckMode.entries.map { SettingsPickerOption(it, it.title, description = it.description) },
        selectedValue = channelCheckMode,
        onOptionSelected = { mode ->
            repo.updateSettings {
                it.copy(
                    autoCheckChannels = mode != ChannelCheckMode.OFF,
                    checkChannelsDuringPlayback = mode == ChannelCheckMode.WHILE_WATCHING
                )
            }
            open = false
        },
        onDismiss = { open = false },
        subtitle = stringResource(R.string.sportsui_settings_checks_run_on_game_pages_and_on_grouped)
    )
}

/** Sports, in Nuvio's settings (next to Live TV). */
@Composable
fun SportsSettingsContent(
    onOpenTeams: () -> Unit = {},
    initialFocusRequester: FocusRequester? = null,
    viewModel: SportsViewModel = hiltViewModel()
) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val f by viewModel.follows.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<String?>(null) }
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    val region = SportsCatalog.regionOf(s)
    val shownCount = SportsCatalog.leagues.count { SportsCatalog.shown(it, s) }
    val links = s.networkChannels.size + s.teamChannels.size + s.leagueChannels.size + s.eventChannels.size
    val fixes = links + s.blocked.size


    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.sportsui_sports),
            subtitle = stringResource(R.string.sportsui_settings_scores_and_schedules_and_which_of_your_channels)
        )
        LazyColumn(
            state = rememberSettingsSearchListState(),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            if (!s.showInSidebar) item(key = "off") {
                SettingsGroupCard {
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_sports_is_turned_off),
                        subtitle = stringResource(R.string.sportsui_settings_the_sports_page_game_reminders_and_scores_on),
                        value = "Turn On",
                        onClick = { update { it.copy(showInSidebar = true) } }
                    )
                }
            }
            item(key = "teams") {
                SettingsGroupCard(title = stringResource(R.string.sportsui_settings_your_teams)) {
                    val names = (f.teams.map { it.name } + f.pins.mapNotNull { SportsCatalog.league(it)?.name } + f.words.map { "\"$it\"" })
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_teams_and_leagues_i_follow),
                        subtitle = if (names.isEmpty()) "Nothing yet. Follow teams and leagues to see them on My Sports."
                        else names.take(6).joinToString(", ") + if (names.size > 6) " and ${names.size - 6} more" else "",
                        value = if (names.isEmpty()) null else names.size.toString(),
                        leadingIcon = Icons.Default.Star,
                        onClick = onOpenTeams,
                        modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_arrange_my_sports),
                        subtitle = stringResource(R.string.sportsui_settings_the_order_of_your_teams_and_leagues_rows),
                        leadingIcon = Icons.Default.Tune,
                        onClick = { com.nuvio.tv.livetv.sports.SportsLaunch.openArrange(); onOpenTeams() }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_your_region),
                        subtitle = stringResource(R.string.sportsui_settings_all_events_shows_your_region_s_leagues_plus),
                        value = SportsCatalog.regionName(region) + if (s.region.isBlank()) " (this TV)" else "",
                        leadingIcon = Icons.Default.Public,
                        onClick = { dialog = "region" }
                    )
                }
            }
            item(key = "watching") {
                SettingsGroupCard(title = stringResource(R.string.sportsui_settings_watching)) {
                    SettingsToggleRow(
                        "Hide Scores",
                        "For when you're watching on catch-up or later. Games show who's playing and when, but not the score",
                        s.hideScores,
                        { update { it.copy(hideScores = !it.hideScores) } }
                    )
                    if (!s.hideScores) {
                        SettingsActionRow(
                            title = stringResource(R.string.sportsui_settings_score_delay),
                            subtitle = stringResource(R.string.sportsui_settings_iptv_runs_behind_the_live_game_scores_game),
                            value = SportsScoreDelay.label(s.scoreDelaySeconds),
                            leadingIcon = Icons.Default.Timer,
                            onClick = { dialog = "scoreDelay" }
                        )
                    }
                    SettingsToggleRow(
                        "Score on the Info Bar",
                        "Shows the live score on Live TV's info bar while you watch a game",
                        s.scoreOnInfoBar,
                        { update { it.copy(scoreOnInfoBar = !it.scoreOnInfoBar) } }
                    )
                    if (s.scoreOnInfoBar) {
                        SettingsToggleRow(
                            "Game Card on the Info Panel",
                            "Shows the game's card in the top right corner when you press OK while watching. Off: only the small score on the info bar",
                            s.cornerCard,
                            { update { it.copy(cornerCard = !it.cornerCard) } }
                        )
                    }
                    SettingsToggleRow(
                        "Pinned Scoreboards",
                        "Pin up to 3 live games (from the info bar or a game's page) and their scores stay in the top-left corner while you watch. Off: the pin button is hidden",
                        s.pinnedScores,
                        { update { it.copy(pinnedScores = !it.pinnedScores) } }
                    )
                    SettingsToggleRow(
                        "Score Pop-ups While Watching",
                        "When the game you're watching full screen scores, a card shows the new score and where the team now sits in the live table. OK on it opens the game panel",
                        s.goalPopups,
                        { update { it.copy(goalPopups = !it.goalPopups) } }
                    )
                    SettingsToggleRow(
                        "Video Window in Sports",
                        "Games play in a window on the Sports page while you browse. Off: games open full screen, and the page uses the whole width",
                        s.videoWindow,
                        { update { it.copy(videoWindow = !it.videoWindow) } }
                    )
                    SettingsToggleRow(
                        "Only Games on My Channels",
                        "Leaves out games none of your channels show. Games of teams you follow always show",
                        s.onlyOnMyChannels,
                        { update { it.copy(onlyOnMyChannels = !it.onlyOnMyChannels) } }
                    )
                    SettingsToggleRow(
                        "Best Channel First",
                        "Sorts by resolution, then FPS. With checks on, working feeds come first.",
                        s.bestChannelFirst,
                        { update { it.copy(bestChannelFirst = !it.bestChannelFirst) } }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.iptv_sports_autoplay),
                        subtitle = stringResource(R.string.iptv_sports_autoplay_hint),
                        value = stringResource(s.gameAutoplay.titleResource()),
                        onClick = { dialog = "gameAutoplay" },
                    )
                    if (s.gameAutoplay == SportsAutoplayMode.CHECK) {
                        SettingsActionRow(
                            title = stringResource(R.string.iptv_sports_autoplay_limit),
                            subtitle = stringResource(R.string.iptv_sports_autoplay_limit_hint),
                            value = s.gameAutoplayChecks.toString(),
                            onClick = { dialog = "gameAutoplayChecks" },
                        )
                    }
                    ChannelChecksSetting(viewModel.repo)
                }
            }
            item(key = "reminders") {
                SettingsGroupCard(title = stringResource(R.string.sportsui_settings_reminders)) {
                    SettingsToggleRow(
                        "Remind Me About My Teams",
                        "A message before your teams play, with a button to watch. Games you set a reminder on are always reminded",
                        s.remindMyTeams,
                        { update { it.copy(remindMyTeams = !it.remindMyTeams) } }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_how_early),
                        subtitle = stringResource(R.string.sportsui_settings_when_the_reminder_comes_up),
                        value = remindLabel(s.remindMinutes),
                        leadingIcon = Icons.Default.Notifications,
                        onClick = { dialog = "remind" }
                    )
                    SettingsToggleRow(
                        "Switch to the Game Automatically",
                        "When a reminder goes off, Nuvio switches to the game a minute before it starts (with 10 seconds to cancel). Only while Nuvio is open. Each game's own choice on its page comes first",
                        s.autoSwitch,
                        { update { it.copy(autoSwitch = !it.autoSwitch) } }
                    )
                    SettingsToggleRow(
                        "Scoring Alerts for My Teams",
                        "A small card in the corner when one of your teams scores, and the final score when the game ends, wherever you are in the app",
                        s.scoringAlerts,
                        { update { it.copy(scoringAlerts = !it.scoringAlerts) } }
                    )
                }
            }
            item(key = "channels") {
                SettingsGroupCard(title = stringResource(R.string.sportsui_channels)) {
                    // The same Channel Order as Live TV settings (Backups, Quick Channels and game pages).
                    SettingsActionRow(
                        title = stringResource(R.string.iptv_backup_order_title),
                        subtitle = stringResource(R.string.iptv_backup_order_row_subtitle),
                        leadingIcon = Icons.Default.Tune,
                        onClick = { dialog = "channelOrder" }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_find_channels_again),
                        subtitle = stringResource(R.string.sportsui_settings_looks_through_your_channels_and_guide_for_today),
                        leadingIcon = Icons.Default.Refresh,
                        onClick = { viewModel.repo.refreshNow(); LiveTvNotice.show(com.nuvio.tv.livetv.sports.sportsText(R.string.sportsui_settings_notice_updating)) }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_channels_from),
                        subtitle = "Each game lists only this region's (or language's) channels, with the others one click away. " +
                            "Also on each game's page",
                        value = ChannelRegions.shortName(s.channelRegion),
                        leadingIcon = Icons.Default.Public,
                        onClick = { dialog = "channelRegion" }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_preferred_channel_groups),
                        subtitle = "Channels in these groups go to the top of every game's list (your UK sports channels, say). " +
                            "Without any, channels from your region come first",
                        value = if (s.preferredGroups.isEmpty()) "None" else s.preferredGroups.size.toString(),
                        leadingIcon = Icons.Default.Star,
                        onClick = { dialog = "groups" }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_your_channel_links),
                        subtitle = stringResource(R.string.sportsui_settings_channels_you_picked_with_fix_channel_for_a),
                        value = if (links == 0) "None" else links.toString(),
                        leadingIcon = Icons.Default.LiveTv,
                        onClick = { dialog = "links" }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_forget_my_channel_fixes),
                        subtitle = stringResource(R.string.sportsui_settings_all_channels_you_picked_or_took_off_with),
                        value = if (fixes == 0) "None" else fixes.toString(),
                        leadingIcon = Icons.Default.Refresh,
                        enabled = fixes > 0,
                        onClick = { dialog = "clear" }
                    )
                }
            }
            item(key = "replays") {
                SettingsGroupCard(title = stringResource(R.string.sportsui_settings_replays_highlights)) {
                    SettingsToggleRow(
                        "Show Highlights",
                        "A finished game's page lists highlights, recaps and big plays. Off: only replays of the whole game (and condensed games, if they're on)",
                        s.showHighlights,
                        { update { it.copy(showHighlights = !it.showHighlights) } }
                    )
                    SettingsToggleRow(
                        "Show Condensed Games",
                        "A finished game's page lists condensed games: the whole game cut down to the action",
                        s.showCondensed,
                        { update { it.copy(showCondensed = !it.showCondensed) } }
                    )
                }
            }
            item(key = "about") {
                Text(
                    text = "Scores, schedules, team logos and colors come from ESPN's free public feed. " +
                        "Some event dates come from sporting-events.org, and the wrestling schedule and logos from TheSportsDB. " +
                        "Darts, snooker, rugby and other sports they don't cover are found in your own TV guide.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextTertiary,
                    modifier = Modifier.padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg)
                )
            }
        }
    }

    val close: () -> Unit = { dialog = null }
    when (dialog) {
        "gameAutoplay" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_sports_autoplay),
            options = SportsAutoplayMode.entries.map { mode ->
                val description = when (mode) {
                    SportsAutoplayMode.OFF -> R.string.iptv_sports_autoplay_off_hint
                    SportsAutoplayMode.IMMEDIATE -> R.string.iptv_sports_autoplay_immediate_hint
                    SportsAutoplayMode.CHECK -> R.string.iptv_sports_autoplay_check_hint
                }
                SettingsPickerOption(mode, stringResource(mode.titleResource()), description = stringResource(description))
            },
            selectedValue = s.gameAutoplay,
            onOptionSelected = { mode -> update { it.copy(gameAutoplayChoice = mode) }; dialog = null },
            onDismiss = { dialog = null },
        )
        "gameAutoplayChecks" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_sports_autoplay_limit),
            options = SportsAutoplay.checkChoices.map { SettingsPickerOption(it, it.toString()) },
            selectedValue = s.gameAutoplayChecks,
            onOptionSelected = { count -> update { it.copy(gameAutoplayChecks = count) }; dialog = null },
            onDismiss = { dialog = null },
        )
        "channelOrder" -> {
            val live by viewModel.liveSettings.collectAsStateWithLifecycle(initialValue = null)
            val playlists by viewModel.playlists.collectAsStateWithLifecycle(initialValue = null)
            val current = live
            if (current != null && playlists != null) BackupOrderDialog(
                settings = current,
                playlists = playlists.orEmpty(),
                addonNames = { viewModel.repo.liveStreamAddonNames() },
                groupNames = viewModel::groupNames,
                onUpdate = viewModel::updateLiveSettings,
                onDismiss = close
            )
        }

        "region" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.sportsui_settings_your_region),
            options = listOf(SettingsPickerOption("", "Same as this TV (${SportsCatalog.regionName(SportsCatalog.deviceRegion())})")) +
                SportsCatalog.regions.map { SettingsPickerOption(it.first, it.second) },
            selectedValue = s.region,
            onOptionSelected = { v -> update { it.copy(region = v) }; close() },
            onDismiss = close
        )
        "channelRegion" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.sportsui_settings_channels_from),
            options = ChannelRegions.all.map { SettingsPickerOption(it.first, it.second) },
            selectedValue = s.channelRegion,
            onOptionSelected = { v -> update { it.copy(channelRegion = v) }; close() },
            onDismiss = close
        )
        "scoreDelay" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.sportsui_settings_score_delay),
            options = SportsScoreDelay.CHOICES.map { SettingsPickerOption(it, SportsScoreDelay.label(it)) },
            selectedValue = s.scoreDelaySeconds,
            onOptionSelected = { v -> update { it.copy(scoreDelaySeconds = v) }; close() },
            onDismiss = close
        )
        "remind" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.sportsui_settings_remind_me),
            options = REMIND_TIMES.map { SettingsPickerOption(it, remindLabel(it)) },
            selectedValue = s.remindMinutes,
            onOptionSelected = { v -> update { it.copy(remindMinutes = v) }; close() },
            onDismiss = close
        )
        "groups" -> GroupsDialog(
            viewModel = viewModel,
            chosen = s.preferredGroups,
            onToggle = { g ->
                val key = g.lowercase().trim()
                update { cur -> cur.copy(preferredGroups = if (key in cur.preferredGroups) cur.preferredGroups - key else cur.preferredGroups + key) }
            },
            onDismiss = close
        )
        "leagues" -> LeaguesDialog(s, onToggle = { l -> update { cur -> SportsCatalog.toggleShown(l, cur) } }, onDismiss = close)
        "links" -> LinksDialog(s, viewModel, onForgetAll = { dialog = "clear" }, onDismiss = close)
        "clear" -> {
            val first = remember { FocusRequester() }
            LiveDialog(onDismiss = close, width = 480.dp) {
                LiveText(stringResource(R.string.sportsui_settings_forget_your_channel_fixes), size = 20.sp, weight = FontWeight.Bold)
                LiveText(
                    stringResource(R.string.sportsui_settings_sports_goes_back_to_finding_channels_by_itself),
                    color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 3
                )
                Spacer(Modifier.height(12.dp))
                MenuItem("Forget Them", Modifier.focusRequester(first)) { viewModel.repo.clearFixes(); close() }
                MenuItem("Cancel") { close() }
            }
            LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
        }
    }
}

@Composable
private fun LeaguesDialog(s: SportsSettings, onToggle: (League) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val leagues = remember(s.region) { SportsCatalog.ordered(s) }
    LiveDialog(onDismiss = onDismiss, width = 620.dp) {
        LiveText(stringResource(R.string.sportsui_settings_leagues_on_the_sports_page), size = 20.sp, weight = FontWeight.Bold)
        LiveText(
            stringResource(R.string.sportsui_settings_ok_turns_one_on_or_off_leagues_you),
            color = NuvioTheme.colors.TextSecondary, size = 13.sp
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(leagues, key = { it.id }) { l ->
                val on = SportsCatalog.shown(l, s)
                LiveFocusRow(
                    modifier = (if (l == leagues.first()) Modifier.focusRequester(first) else Modifier).fillMaxWidth(),
                    onClick = { onToggle(l) }
                ) { focused ->
                    LiveText(if (on) "✓" else " ", color = focusedTextColor(focused), size = 16.sp, weight = FontWeight.Bold)
                    LiveText("${l.sport.icon}  ${l.name}", color = focusedTextColor(focused), size = 15.sp, modifier = Modifier.weight(1f))
                    LiveText(
                        if (l.guideOnly) "From your guide" else l.sport.label,
                        color = if (focused) focusedTextColor(true) else NuvioTheme.colors.TextSecondary, size = 12.sp
                    )
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
}

/** Your channel groups (most channels first, sports-looking ones at the top); OK ticks one. */
@Composable
private fun GroupsDialog(viewModel: SportsViewModel, chosen: Set<String>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val groups = remember {
        viewModel.repo.channelsForPicker()
            .filter { it.group.isNotBlank() }
            .groupingBy { it.group }.eachCount()
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.key.contains("sport", ignoreCase = true) }
                    .thenBy { it.key.lowercase() }
            )
            .map { it.key to it.value }
    }
    LiveDialog(onDismiss = onDismiss, width = 620.dp) {
        LiveText(stringResource(R.string.sportsui_settings_preferred_channel_groups_heading), size = 20.sp, weight = FontWeight.Bold)
        LiveText(
            stringResource(R.string.sportsui_settings_ok_ticks_a_group_its_channels_go_to),
            color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 3
        )
        Spacer(Modifier.height(10.dp))
        if (groups.isEmpty()) LiveText(stringResource(R.string.sportsui_settings_no_channel_groups_yet_add_a_playlist_in), color = NuvioTheme.colors.TextSecondary, size = 13.sp)
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(groups, key = { it.first }) { (g, n) ->
                val on = g.lowercase().trim() in chosen
                LiveFocusRow(
                    modifier = (if (g == groups.first().first) Modifier.focusRequester(first) else Modifier).fillMaxWidth(),
                    onClick = { onToggle(g) }
                ) { focused ->
                    LiveText(if (on) "✓" else " ", color = focusedTextColor(focused), size = 16.sp, weight = FontWeight.Bold)
                    LiveText(g, color = focusedTextColor(focused), size = 15.sp, modifier = Modifier.weight(1f))
                    LiveText("$n", color = if (focused) focusedTextColor(true) else NuvioTheme.colors.TextSecondary, size = 12.sp)
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
}

/** Your channel links, by kind; OK removes one. */
@Composable
private fun LinksDialog(s: SportsSettings, viewModel: SportsViewModel, onForgetAll: () -> Unit, onDismiss: () -> Unit) {
    val links = remember(s.networkChannels, s.teamChannels, s.leagueChannels, s.eventChannels) { viewModel.repo.channelLinks() }
    val requesters = remember(links) { links.map { FocusRequester() } }
    val forgetAll = remember { FocusRequester() }
    // Where focus goes after a removal (the row that took its place), or -1 on opening.
    var focusAt by remember { mutableStateOf(-1) }
    LiveDialog(onDismiss = onDismiss, width = 620.dp) {
        LiveText(stringResource(R.string.sportsui_settings_your_channel_links_heading), size = 20.sp, weight = FontWeight.Bold)
        LiveText(
            stringResource(R.string.sportsui_settings_ok_removes_a_link_its_games_go_back),
            color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 2
        )
        Spacer(Modifier.height(10.dp))
        if (links.isEmpty()) LiveText(
            stringResource(R.string.sportsui_settings_no_links_yet_on_a_game_hold_ok),
            color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 3
        )
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            links.forEachIndexed { i, l ->
                if (i == 0 || links[i - 1].kind != l.kind) item(key = "h:" + l.kind.name) {
                    LiveText(
                        l.kind.heading.uppercase(), color = NuvioTheme.colors.TextSecondary, size = 11.sp, weight = FontWeight.Bold,
                        modifier = Modifier.padding(top = if (i == 0) 0.dp else 10.dp, bottom = 4.dp)
                    )
                }
                item(key = l.kind.name + ":" + l.key) {
                    LiveFocusRow(
                        modifier = Modifier.focusRequester(requesters[i]).fillMaxWidth(),
                        onClick = {
                            viewModel.repo.removeLink(l)
                            LiveTvNotice.show(com.nuvio.tv.livetv.sports.sportsText(R.string.sportsui_settings_notice_removed, l.label))
                            focusAt = i
                        }
                    ) { focused ->
                        LiveText(l.label, color = focusedTextColor(focused), size = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        LiveText(
                            l.channelName ?: "Channel no longer in your playlists",
                            color = if (focused) focusedTextColor(true) else NuvioTheme.colors.TextSecondary, size = 12.sp, maxLines = 1
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        MenuItem("Forget All Channel Fixes", Modifier.focusRequester(forgetAll)) { onForgetAll() }
    }
    LaunchedEffect(links) {
        delay(80)
        val target = when {
            links.isEmpty() -> forgetAll
            focusAt < 0 -> requesters.first()
            else -> requesters[focusAt.coerceAtMost(links.size - 1)]
        }
        runCatching { target.requestFocus() }
    }
}

private fun SportsAutoplayMode.titleResource(): Int = when (this) {
    SportsAutoplayMode.OFF -> R.string.iptv_sports_autoplay_off
    SportsAutoplayMode.IMMEDIATE -> R.string.iptv_sports_autoplay_immediate
    SportsAutoplayMode.CHECK -> R.string.iptv_sports_autoplay_check
}
