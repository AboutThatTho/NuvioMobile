package com.nuvio.tv.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.mobile.SignInPage
import com.nuvio.tv.core.util.withAppLocale

/**
 * Opens [link] in this device's browser, with [copy] (a sign-in code) ready to paste; says so when it can't, as on a TV
 * without a browser. A code's page on a phone opens on top of the app, which closes it once approved ([SignInPage]).
 */
fun Context.openLink(link: String, copy: String? = null) {
    if (copy != null && MobileMode.isPhoneDevice(this) && SignInPage.open(this, if (link.startsWith("http")) link else "https://$link", copy)) return
    if (copy != null) runCatching { getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(copy, copy)) }
    val page = Uri.parse(if (link.startsWith("http")) link else "https://$link")
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(this, withAppLocale().getString(R.string.error_open_browser_failed), Toast.LENGTH_LONG).show() }
}

/**
 * Beside every QR code, on a TV, tablet or phone: the same page opened here, without a second device to scan it with.
 * [page] names it on the button ("Open nuvio.tv/link"); without it the button only says Open, for a pop-up's row of buttons.
 */
@Composable
fun OpenLinkButton(link: String, modifier: Modifier = Modifier, page: String? = null, copy: String? = null) {
    val context = LocalContext.current
    NuvioActionButton(openLinkLabel(page), { context.openLink(link, copy) }, modifier)
}

@Composable
fun openLinkLabel(page: String? = null): String =
    if (page.isNullOrBlank()) stringResource(R.string.app_action_open) else stringResource(R.string.button_mapper_open_page, shownLink(page))

/**
 * Google's page for approving a device's [code]. Not youtube.com/activate or google.com/device, which lead here: a phone
 * can hand those to the YouTube app, and a site on the way can cut the tab off from the setup's phone page, which then can't close it.
 */
internal fun googleCodeLink(code: String): String = "https://accounts.google.com/o/oauth2/device/usercode?user_code=${code.replace(" ", "-")}"

/** An address as people read it: no "https://", and none of the code that follows a "?". */
internal fun shownLink(link: String): String = link.substringAfter("://").removePrefix("www.").substringBefore('?').trimEnd('/')
