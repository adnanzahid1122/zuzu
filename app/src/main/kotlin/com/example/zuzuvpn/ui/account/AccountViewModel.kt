package com.example.zuzuvpn.ui.account

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.zuzuvpn.BuildConfig
import com.example.zuzuvpn.ZuzuApplication
import com.example.zuzuvpn.delivery.AccountState
import com.example.zuzuvpn.delivery.EmailVerificationOutcome
import com.example.zuzuvpn.delivery.RegisteredDevice
import com.example.zuzuvpn.delivery.SignInOutcome
import com.example.zuzuvpn.delivery.VerificationLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which part of the account flow is shown. */
sealed interface AccountStage {
    /** Sign-in / create-account form. */
    data object Form : AccountStage

    /**
     * A confirmation link was e-mailed: right after registration ([afterSignIn] false) or because a
     * sign-in answered EMAIL_NOT_VERIFIED ([afterSignIn] true). [email] is what the user typed.
     */
    data class VerificationPending(val email: String?, val afterSignIn: Boolean, val notice: VerifyNotice? = null) : AccountStage {
        override fun toString() = "VerificationPending(afterSignIn=$afterSignIn, notice=$notice)"
    }

    /** An opened confirmation link is being checked with the backend. */
    data object Verifying : AccountStage

    /** The backend's answer for an opened link (never assumed: only [EmailVerificationOutcome.Verified] is success). */
    data class VerificationResult(val outcome: EmailVerificationOutcome) : AccountStage
}

enum class VerifyNotice { Resent, StillPending, PasswordNeeded, PastedLinkInvalid }

data class AccountFormState(
    val busy: Boolean = false,
    /** Backend error code (e.g. INVALID_CREDENTIALS) or NETWORK / KEYSTORE; mapped to text by the screen. */
    val error: String? = null,
    val limit: Int = 0,
    val limitDevices: List<RegisteredDevice> = emptyList(),
    val stage: AccountStage = AccountStage.Form,
    /** SystemClock.elapsedRealtime() before which "send a new link" stays disabled. */
    val resendAvailableAt: Long = 0,
)

class AccountViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as ZuzuApplication).container
    private val account = container.account
    val state: StateFlow<AccountState> = account.state

    private val form = MutableStateFlow(AccountFormState())
    val formState: StateFlow<AccountFormState> = form.asStateFlow()

    /**
     * The password typed for a registration or sign-in that is waiting for e-mail confirmation, kept
     * in memory only so "send a new link" and "sign in" work without typing it again (the backend
     * e-mails a new link when a correct password meets an unconfirmed address). Never saved.
     */
    private var pending: Pair<String, String>? = null

    /** A confirmation link opened from outside the app (App Link) and not yet taken. */
    val incomingLink: StateFlow<VerificationLink.Parsed?> = container.verificationLinks.pending

    /** Takes the opened link (exactly once) and confirms it. Called while the account screen is shown. */
    fun takeIncomingLink() {
        container.verificationLinks.take()?.let(::confirm)
    }

    fun signIn(email: String, password: String, register: Boolean) {
        val trimmed = email.trim()
        run(trimmed, password, Origin.Form) { account.signIn(trimmed, password, register) }
    }

    fun replace(device: RegisteredDevice) = run(null, null, Origin.Form) { account.replaceDevice(device.id) }

    fun cancelReplace() {
        account.abandonPendingSignIn()
        form.value = AccountFormState()
    }

    /** "Send a new link": a sign-in with the remembered credentials; the backend re-sends on EMAIL_NOT_VERIFIED. */
    fun resendLink() {
        if (SystemClock.elapsedRealtime() < form.value.resendAvailableAt) return
        retryPending(Origin.Resend)
    }

    /** "I've confirmed it, sign in". */
    fun continueAfterConfirming() = retryPending(Origin.Continue)

    /** After a confirmed link: sign in directly if the password is still known, otherwise show the form. */
    fun signInAfterVerification() {
        if (pending != null) retryPending(Origin.Continue) else backToForm()
    }

    /** A link pasted from the e-mail (when it did not open the app by itself). */
    fun confirmPastedLink(text: String) {
        when (val parsed = VerificationLink.parse(text, BuildConfig.WEB_BASE_URL)) {
            null -> setPendingNotice(VerifyNotice.PastedLinkInvalid)
            else -> confirm(parsed)
        }
    }

    fun backToForm() {
        pending = null
        form.value = AccountFormState()
    }

    fun signOut() {
        viewModelScope.launch {
            form.update { it.copy(busy = true) }
            account.signOut()
            form.value = AccountFormState()
        }
    }

    /** Credentials remembered for a device-limit replacement or a pending confirmation never outlive this screen. */
    override fun onCleared() {
        pending = null
        account.abandonPendingSignIn()
    }

    private fun retryPending(origin: Origin) {
        val credentials = pending
        if (credentials == null) {
            setPendingNotice(VerifyNotice.PasswordNeeded)
            return
        }
        run(credentials.first, credentials.second, origin) { account.signIn(credentials.first, credentials.second, register = false) }
    }

    private fun setPendingNotice(notice: VerifyNotice) {
        form.update { current ->
            val stage = current.stage as? AccountStage.VerificationPending ?: AccountStage.VerificationPending(pending?.first, afterSignIn = true)
            current.copy(stage = stage.copy(notice = notice), error = null)
        }
    }

    /** Checks a link with the backend. A link takes priority over whatever the screen was showing. */
    private fun confirm(link: VerificationLink.Parsed) {
        when (link) {
            VerificationLink.Parsed.Malformed -> form.value = AccountFormState(stage = AccountStage.VerificationResult(EmailVerificationOutcome.InvalidLink))
            is VerificationLink.Parsed.Token -> viewModelScope.launch {
                form.value = AccountFormState(busy = true, stage = AccountStage.Verifying)
                val outcome = account.confirmEmail(link.value)
                form.value = AccountFormState(stage = AccountStage.VerificationResult(outcome))
            }
        }
    }

    private enum class Origin { Form, Resend, Continue }

    private fun run(email: String?, password: String?, origin: Origin, block: suspend () -> SignInOutcome) {
        if (form.value.busy) return
        viewModelScope.launch {
            val before = form.value
            form.update { it.copy(busy = true, error = null) }
            val outcome = block()
            val cooldown = SystemClock.elapsedRealtime() + RESEND_INTERVAL_MS
            form.value = when (outcome) {
                SignInOutcome.Success -> {
                    pending = null
                    AccountFormState()
                }
                is SignInOutcome.DeviceLimit -> AccountFormState(limit = outcome.limit, limitDevices = outcome.devices)
                SignInOutcome.VerificationPending -> {
                    if (email != null && password != null) pending = email to password
                    AccountFormState(stage = AccountStage.VerificationPending(email, afterSignIn = false), resendAvailableAt = cooldown)
                }
                SignInOutcome.EmailNotVerified -> {
                    if (email != null && password != null) pending = email to password
                    val notice = when (origin) {
                        Origin.Form -> null
                        Origin.Resend -> VerifyNotice.Resent
                        Origin.Continue -> VerifyNotice.StillPending
                    }
                    // A retry from the confirmation screen keeps its wording (registered vs. blocked at sign-in).
                    val afterSignIn = origin == Origin.Form || (before.stage as? AccountStage.VerificationPending)?.afterSignIn ?: true
                    AccountFormState(stage = AccountStage.VerificationPending(email, afterSignIn, notice), resendAvailableAt = cooldown)
                }
                is SignInOutcome.Failed ->
                    if (origin == Origin.Form) {
                        AccountFormState(error = outcome.code)
                    } else {
                        // Stay on the confirmation screen and show why the retry failed.
                        before.copy(busy = false, error = outcome.code)
                    }
            }
        }
    }

    private companion object {
        /** The backend sends at most one verification e-mail per minute per account. */
        const val RESEND_INTERVAL_MS = 60_000L
    }
}
