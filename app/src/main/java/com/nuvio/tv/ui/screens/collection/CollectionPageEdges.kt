package com.nuvio.tv.ui.screens.collection

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.theme.NuvioTheme

/** Where a collection page's things start and end: a phone's own margin, not a TV's. */
@Composable
internal fun collectionEdge(): Dp = mobileDp(NuvioTheme.spacing.xxxl, 16.dp)

/** The room above a collection page's heading: little under a phone's Back button, which has its own line. */
@Composable
internal fun collectionTop(): Dp = if (rememberIsPhoneDevice()) NuvioTheme.spacing.sm else NuvioTheme.spacing.xxxl
