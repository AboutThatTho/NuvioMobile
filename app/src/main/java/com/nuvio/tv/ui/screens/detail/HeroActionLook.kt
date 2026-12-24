package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.Border
import com.nuvio.tv.ui.components.skinControlRing
import com.nuvio.tv.ui.components.skinControlShape
import com.nuvio.tv.ui.components.skinNavContent
import com.nuvio.tv.ui.components.skinNavFill
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * Fork: how the buttons beside Play on a title's page are highlighted (library, bell, watched, rating, trailer). Classic
 * fills them with the accent; a theme with a highlight of its own uses that. Their size and keys are HeroSection's.
 */

@Composable
internal fun heroActionFocusFill(): Color = skinNavFill(focused = true, classic = NuvioTheme.colors.Secondary)

@Composable
internal fun heroActionFocusInk(): Color = skinNavContent(focused = true, classic = NuvioTheme.colors.OnSecondary)

@Composable
internal fun heroActionRing(): Border = Border(skinControlRing(NuvioTheme.spacing.xxs), shape = skinControlShape()) // theme-check: ok: the one place for these buttons
