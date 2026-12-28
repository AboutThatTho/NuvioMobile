package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ondemand.OnDemandFirst
import com.nuvio.tv.livetv.ondemand.OnDemandPlayerEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The "Play From On Demand First" switch. */
@Composable
internal fun OnDemandFirstRow(on: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current.applicationContext
    SettingsToggleRow(stringResource(R.string.on_demand_first), stringResource(R.string.on_demand_first_sub), on, {
        onChange(!on)
        if (!on) CoroutineScope(Dispatchers.IO).launch { // Finishes also when the page is left at once
            runCatching {
                OnDemandFirst.letPlayPick(EntryPointAccessors.fromApplication(context, OnDemandPlayerEntryPoint::class.java).playerSettingsDataStore())
            }
        }
    })
}
