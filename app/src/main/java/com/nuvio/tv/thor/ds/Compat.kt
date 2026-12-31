package com.nuvio.tv.thor.ds

/**
 * Stand-ins for parts of the old Nuvio Thor app (NuvioMobile) that Nuvio Thor on Nuvio Launcher leaves out: the radio's
 * ring show and the diagnostics sheet. The ported code keeps calling them; here they do nothing.
 */
internal object RadioRings {
    val running: Boolean get() = false
}

internal object ThorDiagnostics {
    fun show() = Unit
    fun attach(activity: android.app.Activity) = Unit
}

@androidx.compose.runtime.Composable
internal fun ThorDiagnosticsOverlay() = Unit
