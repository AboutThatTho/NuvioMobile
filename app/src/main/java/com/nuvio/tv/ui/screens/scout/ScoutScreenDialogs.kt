@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.scout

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
import com.nuvio.tv.core.scout.ScoutAnswers
import com.nuvio.tv.core.scout.ScoutTime
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.theme.NuvioTheme

internal enum class ScoutWhoLabel { JUST_ME, FAMILY, WITH_ONE, COUNT }

/** With nobody else ticked, the chip names Family night when it is on rather than saying "Just me". */
internal fun scoutWhoLabel(joined: Int, family: Boolean): ScoutWhoLabel = when {
    joined == 0 -> if (family) ScoutWhoLabel.FAMILY else ScoutWhoLabel.JUST_ME
    joined == 1 -> ScoutWhoLabel.WITH_ONE
    else -> ScoutWhoLabel.COUNT
}

@Composable
internal fun ScoutLengthDropDown(answers: ScoutAnswers, onChoose: (ScoutTime) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    ScoutDropDown(onDismiss) {
        Column(Modifier.heightIn(max = ScoutDropDownTallest).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            ScoutTime.choicesFor(answers.watch).forEach { time ->
                ScoutOptionRow(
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
internal fun ScoutWhoDialog(
    state: ScoutScreenState,
    profiles: List<UserProfile>,
    pictures: Map<Int, String>,
    activeId: Int,
    viewModel: ScoutViewModel,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.scout_q_who), subtitle = stringResource(R.string.scout_who_hint)) {
        Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            profiles.sortedBy { it.id != activeId }.forEachIndexed { index, profile ->
                val own = profile.id == activeId
                ScoutOptionRow(
                    label = profile.name,
                    on = own || profile.id in state.others,
                    onClick = { if (!own) viewModel.pressProfile(profile) },
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                    note = if (own) stringResource(R.string.scout_who_you) else null,
                    leading = { ProfileAvatarCircle(profile.name, profile.avatarColorHex, size = NuvioTheme.spacing.xxl, avatarImageUrl = pictures[profile.id]) }
                )
            }
            ScoutOptionRow(
                label = stringResource(R.string.scout_family_night),
                on = state.answers.family || state.kids,
                onClick = viewModel::pressFamily,
                note = stringResource(R.string.scout_family_suitable),
                leading = { Icon(Icons.Default.Groups, null, Modifier.size(NuvioTheme.spacing.xxl)) }
            )
        }
    }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
}
