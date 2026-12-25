package com.nuvio.tv.ui.screens.settings

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.ThemeUploadServer
import com.nuvio.tv.core.util.readAppLogoBytes
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.ui.theme.MyTheme
import com.nuvio.tv.ui.theme.MyThemes
import com.nuvio.tv.ui.theme.UserTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** The code to scan, or why there is none. */
data class ThemeUpload(val code: Bitmap? = null, val address: String? = null, val problem: String? = null)

/** Your Themes: the profile's added themes, and the page they are sent from. */
@HiltViewModel
class MyThemesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: ThemeDataStore
) : ViewModel() {
    val themes: StateFlow<List<MyTheme>?> = store.myThemes.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val shown = MutableStateFlow<ThemeUpload?>(null)
    /** Null: the page isn't open. */
    val upload: StateFlow<ThemeUpload?> = shown.asStateFlow()

    private var server: ThemeUploadServer? = null
    private val logo by lazy { context.readAppLogoBytes() }

    fun remove(theme: MyTheme) {
        viewModelScope.launch { store.removeTheme(theme) }
    }

    fun open() {
        close()
        val words = context.withAppLocale()
        if (themes.value.orEmpty().size >= MyThemes.MOST) return show(ThemeUpload(problem = words.getString(R.string.my_themes_full)))
        val ip = DeviceIpAddress.get(context) ?: return show(ThemeUpload(problem = words.getString(R.string.error_network_required)))
        val started = ThemeUploadServer.start(context, ::added, { logo })
            ?: return show(ThemeUpload(problem = words.getString(R.string.error_server_ports_unavailable)))
        server = started
        val address = "http://$ip:${started.listeningPort}"
        show(ThemeUpload(QrCodeGenerator.generate(address, 512), address))
    }

    fun close() {
        server?.stop()
        server = null
        shown.value = null
    }

    private fun show(state: ThemeUpload) {
        shown.value = state
    }

    /** On the server's own thread, which waits for the answer it sends back. */
    private fun added(theme: UserTheme): Boolean {
        runBlocking { store.addTheme(theme) } ?: return false
        viewModelScope.launch {
            delay(CLOSE_AFTER_MS) // The browser gets its answer first.
            close()
        }
        return true
    }

    override fun onCleared() = close()

    private companion object {
        const val CLOSE_AFTER_MS = 1_000L
    }
}
