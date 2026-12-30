package com.nuvio.tv.youtube

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** What nuTube's top line shows of the account: the bell and the You page for one signed in, and its picture. */
internal data class HeaderAccount(val signedIn: Boolean, val picture: String?)

/**
 * The account as it was last seen on this device, for each profile. Looking it up takes a moment after the app starts,
 * so the right of the top line came in after the tabs, and pushed them aside.
 */
internal object NuTubeLastAccount {
    private const val FILE = "nutube_last_account"

    private fun saved(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE) // sync-check: ok: a copy of this device's own sign-in, for the first moment

    private val profile get() = YouTubeAccountScopes.activeProfile

    fun of(context: Context): HeaderAccount = saved(context).let {
        HeaderAccount(it.getBoolean("signed_$profile", false), it.getString("picture_$profile", null))
    }

    fun keep(context: Context, signedIn: Boolean, picture: String?) {
        saved(context).edit().putBoolean("signed_$profile", signedIn).putString("picture_$profile", picture.takeIf { signedIn }).apply()
    }
}

/** [account] once it has been looked up; until then the one from last time. */
internal fun headerAccount(account: YouTubeAccountState, last: HeaderAccount): HeaderAccount =
    if (!account.checked) last
    else HeaderAccount(account.signedIn, account.accounts.firstOrNull { it.selected }?.avatar?.takeIf { it.isNotBlank() })

@Composable
internal fun rememberHeaderAccount(account: YouTubeAccountState): HeaderAccount {
    val context = LocalContext.current
    val last = remember { NuTubeLastAccount.of(context) }
    return remember(account, last) { headerAccount(account, last) }
}
