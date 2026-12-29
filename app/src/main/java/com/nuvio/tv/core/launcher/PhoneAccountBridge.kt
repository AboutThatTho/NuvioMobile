package com.nuvio.tv.core.launcher

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * What the first-run setup offers to connect from the phone after the Nuvio sign-in, in this order. Each can be skipped.
 * [DRIVE] only comes up inside [SYNC], when the saved setup can't open here yet: an older backup to start from.
 */
internal enum class PhoneAccount(val id: String) { SYNC("sync"), DRIVE("drive"), YOUTUBE("youtube") }

/**
 * The offer the phone shows now. Once its sign-in is [started] it holds the service's own sign-in page ([link]) and the
 * [code] to enter there, or the [message] that says why that didn't work. [locked]: Setup Sync keeps the setup on our
 * own server rather than in Google Drive, and the page says so. [looking]: whether this account already has a saved
 * setup isn't known yet, or its backup is being brought in. [found]: it has, and this TV has one too, so the page asks which to use.
 */
internal data class PhoneAccountStep(
    val account: PhoneAccount,
    val started: Boolean = false,
    val link: String? = null,
    val code: String? = null,
    val message: String? = null,
    val locked: Boolean = false,
    val looking: Boolean = false,
    val found: Boolean = false
)

/**
 * Between the setup (ui/screens/setup/SetupPhoneAccounts) and the phone page. The page is plain http on the home
 * network, so only yes, no and a service's one-time code may pass here: never a password, a token or a sync
 * key. The person signs in on the service's own https page, and the TV gets the sign-in from the service.
 */
internal object PhoneAccountBridge {
    /** [combine]: keep both setups, where one was [PhoneAccountStep.found]. */
    data class Answer(val account: PhoneAccount, val yes: Boolean, val combine: Boolean = false)

    /** Offers are still to come: the phone page waits for them before it goes on to the TV's switches. */
    val pending = MutableStateFlow(false)
    val step = MutableStateFlow<PhoneAccountStep?>(null)
    private val given = MutableSharedFlow<Answer>(extraBufferCapacity = 4)
    val answers: SharedFlow<Answer> = given

    /** The phone answered the offer [id]. False when that isn't the one on offer (a late tap). */
    fun answer(id: String?, yes: Boolean, combine: Boolean = false): Boolean {
        val account = step.value?.account?.takeIf { it.id == id } ?: return false
        return given.tryEmit(Answer(account, yes, combine))
    }

    /** For the phone page's status; null when nothing is on offer. */
    fun status(): Map<String, Any?>? = step.value?.let {
        mapOf("id" to it.account.id, "started" to it.started, "link" to it.link, "code" to it.code, "message" to it.message, "locked" to it.locked, "looking" to it.looking, "found" to it.found)
    }
}
