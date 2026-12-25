package com.nuvio.tv.thor.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/** A time of day in the TV's own format ("9:30 PM"). */
internal fun clockText(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

/** The time now, ticking every [step] ms while on screen. */
@Composable
internal fun rememberNow(step: Long = 30_000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(step) { while (true) { delay(step); now = System.currentTimeMillis() } }
    return now
}
