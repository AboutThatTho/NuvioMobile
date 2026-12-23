@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.discover

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.DiscoverAnswers
import com.nuvio.tv.core.discover.DiscoverTime
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.theme.NuvioTheme

internal enum class DiscoverWhoLabel { JUST_ME, FAMILY, WITH_ONE, COUNT }

/** With nobody else ticked, the chip names Family night when it is on rather than saying "Just me". */
internal fun discoverWhoLabel(joined: Int, family: Boolean): DiscoverWhoLabel = when {
    joined == 0 -> if (family) DiscoverWhoLabel.FAMILY else DiscoverWhoLabel.JUST_ME
    joined == 1 -> DiscoverWhoLabel.WITH_ONE
    else -> DiscoverWhoLabel.COUNT
}

@Composable
internal fun DiscoverLengthDropDown(answers: DiscoverAnswers, onChoose: (DiscoverTime) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    DiscoverDropDown(onDismiss) {
        Column(Modifier.heightIn(max = DiscoverDropDownTallest).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            DiscoverTime.choicesFor(answers.watch).forEach { time ->
                DiscoverOptionRow(
                    label = stringResource(time.labelRes),
                    on = answers.time == time,
                    onClick = { onChoose(time) },
                    modifier = if (answers.time == time) Modifier.focusRequester(first) else Modifier
                )
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
}

@Composable
internal fun DiscoverWhoDialog(
    state: DiscoverScreenState,
    profiles: List<UserProfile>,
    pictures: Map<Int, String>,
    activeId: Int,
    viewModel: DiscoverViewModel,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.discover_q_who), subtitle = stringResource(R.string.discover_who_hint)) {
        Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            profiles.sortedBy { it.id != activeId }.forEachIndexed { index, profile ->
                val own = profile.id == activeId
                DiscoverOptionRow(
                    label = profile.name,
                    on = own || profile.id in state.others,
                    onClick = { if (!own) viewModel.pressProfile(profile) },
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                    note = if (own) stringResource(R.string.discover_who_you) else null,
                    leading = { ProfileAvatarCircle(profile.name, profile.avatarColorHex, size = NuvioTheme.spacing.xxl, avatarImageUrl = pictures[profile.id]) }
                )
            }
            DiscoverOptionRow(
                label = stringResource(R.string.discover_family_night),
                on = state.answers.family || state.kids,
                onClick = viewModel::pressFamily,
                note = stringResource(R.string.discover_family_suitable),
                leading = { Icon(Icons.Default.Groups, null, Modifier.size(NuvioTheme.spacing.xxl)) }
            )
        }
    }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
}
