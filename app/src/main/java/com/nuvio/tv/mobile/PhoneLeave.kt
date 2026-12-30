package com.nuvio.tv.mobile

/**
 * Back on Home leaves a phone's app open behind the others, as the Home button does. It used to close its window, and
 * coming back from the recent apps then went through the start-up screen. [fullExit] (Full Exit on Close) still closes it.
 */
internal fun backKeepsPhoneOpen(fullExit: Boolean): Boolean = MobileMode.phoneDevice && !fullExit
