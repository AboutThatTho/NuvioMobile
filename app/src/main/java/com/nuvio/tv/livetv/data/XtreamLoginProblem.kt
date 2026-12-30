package com.nuvio.tv.livetv.data

import java.text.DateFormat
import java.util.Date
import org.json.JSONObject

/**
 * What an Xtream login's own details ("user_info") say is wrong with it, or null when it is fine. An account that ran
 * out or is blocked is often also "not signed in", so that comes last: the name and password aren't what to check then.
 * In English, as saved; `KnownText` shows it in the app's language.
 */
internal fun xtreamLoginProblem(user: JSONObject): String? {
    val ends = user.optString("exp_date").toLongOrNull()?.takeIf { it > 0 }?.times(1000)
    if (ends != null && ends < System.currentTimeMillis()) return "Account expired on ${DateFormat.getDateInstance().format(Date(ends))}"
    val status = user.optString("status")
    if (status.isNotBlank() && status != "null" && !status.equals("Active", ignoreCase = true)) return "Account $status"
    return if (user.optString("auth") == "0") "Login failed: check the username and password" else null
}
