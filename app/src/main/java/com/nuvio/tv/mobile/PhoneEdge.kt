package com.nuvio.tv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Where an upright phone's pages start and end. The guide keeps less: it needs the width. */
internal val PHONE_EDGE = 16.dp

/** [PHONE_EDGE] on a page that is drawn at a scale of its own (Sports, Calendar, Music): the same on the screen as on any other. */
@Composable
internal fun phoneEdge(): Dp = unscaled(PHONE_EDGE)

/** [size] as it would be on a page without a scale of its own. */
@Composable
internal fun unscaled(size: Dp): Dp = size * (LocalConfiguration.current.densityDpi / 160f / LocalDensity.current.density)
