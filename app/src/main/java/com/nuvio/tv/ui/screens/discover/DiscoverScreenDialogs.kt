@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.discover

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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

/**
 * Who the picks are for. With one profile it's a choice of two, and OK picks one and closes. With more, you are always in
 * (a row the remote passes over), OK ticks the others and Family night, and Done closes.
 */
@Composable
internal fun DiscoverWhoDialog(
    others: Set<Int>,
    family: Boolean,
    /** A kids profile: the picks are always suitable for everyone. */
    kids: Boolean,
    profiles: List<UserProfile>,
    pictures: Map<Int, String>,
    activeId: Int,
    onProfile: (UserProfile) -> Unit,
    onFamily: () -> Unit,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    val start = Modifier.focusRequester(first)
    val own = profiles.firstOrNull { it.id == activeId }
    val rest = profiles.filter { it.id != activeId }
    val picture: @Composable (UserProfile) -> Unit = {
        ProfileAvatarCircle(it.name, it.avatarColorHex, size = NuvioTheme.spacing.xxl, avatarImageUrl = pictures[it.id])
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.discover_q_who),
        subtitle = if (rest.isEmpty()) null else stringResource(R.string.discover_who_hint)
    ) {
        Column(
            // Room for the highlighted row, which grows a little: the scroll clips at its edges.
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            if (rest.isEmpty()) {
                if (!kids) DiscoverOptionRow(
                    label = stringResource(R.string.discover_just_me),
                    on = !family,
                    onClick = { if (family) onFamily(); onDismiss() },
                    modifier = if (family) Modifier else start,
                    leading = own?.let { { picture(it) } }
                )
            } else {
                own?.let {
                    DiscoverOptionRow(
                        label = it.name,
                        on = true,
                        onClick = {},
                        modifier = Modifier.focusProperties { canFocus = false },
                        note = stringResource(R.string.discover_who_you),
                        enabled = false,
                        leading = { picture(it) }
                    )
                }
                rest.forEachIndexed { index, profile ->
                    DiscoverOptionRow(
                        label = profile.name,
                        on = profile.id in others,
                        onClick = { onProfile(profile) },
                        modifier = if (index == 0) start else Modifier,
                        leading = { picture(profile) }
                    )
                }
            }
            DiscoverOptionRow(
                label = stringResource(R.string.discover_family_night),
                on = family || kids,
                onClick = {
                    if (rest.isNotEmpty()) onFamily()
                    else {
                        if (!family) onFamily()
                        onDismiss()
                    }
                },
                modifier = if (rest.isEmpty() && (family || kids)) start else Modifier,
                note = stringResource(R.string.discover_family_suitable),
                leading = { Icon(Icons.Default.Groups, null, Modifier.size(NuvioTheme.spacing.xxl)) }
            )
        }
        if (rest.isNotEmpty()) NuvioActionButton(stringResource(R.string.discover_picks_quick_done), onDismiss, Modifier.align(Alignment.End), primary = true)
    }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
}
