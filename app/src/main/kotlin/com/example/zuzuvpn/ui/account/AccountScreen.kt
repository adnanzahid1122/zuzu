package com.example.zuzuvpn.ui.account

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.zuzuvpn.BuildConfig
import com.example.zuzuvpn.R
import com.example.zuzuvpn.delivery.AccountState
import com.example.zuzuvpn.delivery.EmailVerificationOutcome
import com.example.zuzuvpn.delivery.SignOutReason
import com.example.zuzuvpn.ui.theme.ZuzuColors
import kotlinx.coroutines.delay

/** Sign in / create account. Device enrollment happens automatically after a successful sign-in. */
@Composable
fun AccountScreen(onBack: () -> Unit, viewModel: AccountViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.formState.collectAsStateWithLifecycle()
    var register by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    // Not saveable: the password is never written to saved instance state.
    var password by androidx.compose.runtime.remember { mutableStateOf("") }

    // Signed in (enrollment done): return to Settings. Not while an opened confirmation link is shown.
    LaunchedEffect(state, form.stage) { if (state is AccountState.SignedIn && form.stage == AccountStage.Form) onBack() }
    // After registration or an unconfirmed sign-in, the way back leads to "Sign in", not "Create account".
    LaunchedEffect(form.stage) { if (form.stage is AccountStage.VerificationPending) register = false }

    // A confirmation link that opened the app (ZuzuApp navigated here): confirm it now.
    val incomingLink by viewModel.incomingLink.collectAsStateWithLifecycle()
    LaunchedEffect(incomingLink) { if (incomingLink != null) viewModel.takeIncomingLink() }

    if (form.stage != AccountStage.Form) {
        VerificationContent(form, onBack = onBack, viewModel = viewModel)
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null, tint = ZuzuColors.TextSecondary)
                }
                Text(
                    stringResource(if (register) R.string.account_title_create else R.string.account_title_sign_in),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            val ended = (state as? AccountState.SignedOut)?.reason
            endedText(ended)?.let { Text(stringResource(it), color = ZuzuColors.Warning, style = MaterialTheme.typography.bodyMedium) }

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ZuzuColors.NavyRaised,
                unfocusedContainerColor = ZuzuColors.NavyRaised,
                focusedBorderColor = ZuzuColors.ElectricBlue,
                unfocusedBorderColor = ZuzuColors.Outline,
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(stringResource(R.string.account_email)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.account_password)) },
                supportingText = if (register) ({ Text(stringResource(R.string.account_password_hint)) }) else null,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            form.error?.let { Text(stringResource(errorText(it)), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Button(
                onClick = { viewModel.signIn(email, password, register) },
                enabled = !form.busy && email.isNotBlank() && password.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = ZuzuColors.ElectricBlue),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(stringResource(if (form.busy) R.string.account_working else if (register) R.string.account_create else R.string.account_sign_in))
            }
            if (!register) ForgotPasswordButton(enabled = !form.busy)
            TextButton(onClick = { register = !register }, enabled = !form.busy) {
                Text(stringResource(if (register) R.string.account_switch_to_sign_in else R.string.account_switch_to_create), color = ZuzuColors.ElectricBlueBright)
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.account_device_note), style = MaterialTheme.typography.bodySmall, color = ZuzuColors.TextMuted)
        }
    }

    if (form.limitDevices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = viewModel::cancelReplace,
            title = { Text(stringResource(R.string.account_limit_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pluralStringResource(R.plurals.account_limit_body, form.limit, form.limit))
                    form.limitDevices.forEach { device ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(device.label, style = MaterialTheme.typography.bodyMedium)
                                device.lastSeenAt?.let { Text(it.take(10), style = MaterialTheme.typography.bodySmall, color = ZuzuColors.TextMuted) }
                            }
                            TextButton(onClick = { viewModel.replace(device) }, enabled = !form.busy) { Text(stringResource(R.string.account_limit_replace)) }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = viewModel::cancelReplace) { Text(stringResource(R.string.account_limit_cancel)) } },
        )
    }
}

private fun endedText(reason: SignOutReason?): Int? = when (reason) {
    SignOutReason.DeviceRevoked -> R.string.account_ended_revoked
    SignOutReason.AccountDisabled -> R.string.account_ended_disabled
    SignOutReason.SessionExpired -> R.string.account_ended_expired
    SignOutReason.SignedOut, null -> null
}

private fun errorText(code: String): Int = when (code) {
    "INVALID_CREDENTIALS" -> R.string.account_error_invalid_credentials
    "EMAIL_NOT_VERIFIED" -> R.string.account_verify_still_pending
    "EMAIL_IN_USE" -> R.string.account_error_email_in_use
    "WEAK_PASSWORD", "BAD_REQUEST" -> R.string.account_error_weak_password
    "ACCOUNT_DISABLED" -> R.string.account_error_disabled
    "TOO_MANY_REQUESTS" -> R.string.account_error_rate_limited
    "NETWORK" -> R.string.account_error_network
    "KEYSTORE" -> R.string.account_error_keystore
    else -> R.string.account_error_generic
}

/** Confirmation-link states: link sent, link being checked, link result. */
@Composable
private fun VerificationContent(form: AccountFormState, onBack: () -> Unit, viewModel: AccountViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val title = when (val stage = form.stage) {
                is AccountStage.VerificationResult -> if (stage.outcome == EmailVerificationOutcome.Verified) R.string.account_verified_title else R.string.account_verify_failed_title
                else -> R.string.account_verify_title
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null, tint = ZuzuColors.TextSecondary)
                }
                Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            }
            when (val stage = form.stage) {
                is AccountStage.VerificationPending -> PendingContent(stage, form, viewModel)
                AccountStage.Verifying -> Text(stringResource(R.string.account_verifying), style = MaterialTheme.typography.bodyLarge)
                is AccountStage.VerificationResult -> ResultContent(stage.outcome, form, viewModel)
                AccountStage.Form -> Unit
            }
        }
    }
}

@Composable
private fun PendingContent(stage: AccountStage.VerificationPending, form: AccountFormState, viewModel: AccountViewModel) {
    val body = when {
        stage.afterSignIn && stage.email != null -> stringResource(R.string.account_verify_required_body, stage.email)
        stage.email != null -> stringResource(R.string.account_verify_sent_body, stage.email)
        else -> stringResource(R.string.account_verify_sent_body_no_email)
    }
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
    Text(stringResource(R.string.account_verify_spam_hint), style = MaterialTheme.typography.bodySmall, color = ZuzuColors.TextMuted)

    val notice = when (stage.notice) {
        VerifyNotice.Resent -> R.string.account_verify_resent
        VerifyNotice.StillPending -> R.string.account_verify_still_pending
        VerifyNotice.PasswordNeeded -> R.string.account_verify_password_needed
        VerifyNotice.PastedLinkInvalid -> R.string.account_verify_paste_invalid
        null -> null
    }
    notice?.let { Text(stringResource(it), color = ZuzuColors.Warning, style = MaterialTheme.typography.bodyMedium) }
    // After "Create account", a wrong password on sign-in means the address most likely already had an
    // account (registration answers the same either way and never changes an existing password).
    val existingAccount = !stage.afterSignIn && form.error == "INVALID_CREDENTIALS"
    form.error?.let {
        Text(
            stringResource(if (existingAccount) R.string.account_verify_existing_account else errorText(it)),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (existingAccount) ForgotPasswordButton(enabled = !form.busy)

    Button(
        onClick = viewModel::continueAfterConfirming,
        enabled = !form.busy,
        colors = ButtonDefaults.buttonColors(containerColor = ZuzuColors.ElectricBlue),
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) {
        Text(stringResource(if (form.busy) R.string.account_working else R.string.account_verify_continue))
    }

    // Seconds until the backend allows another verification e-mail (it sends at most one a minute).
    var remaining by androidx.compose.runtime.remember { mutableStateOf(0L) }
    LaunchedEffect(form.resendAvailableAt) {
        while (true) {
            remaining = ((form.resendAvailableAt - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)
            if (remaining == 0L) break
            delay(1000)
        }
    }
    OutlinedButton(
        onClick = viewModel::resendLink,
        enabled = !form.busy && remaining == 0L,
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) {
        Text(if (remaining > 0) stringResource(R.string.account_verify_resend_wait, remaining.toInt()) else stringResource(R.string.account_verify_resend))
    }

    // When the link opened in the browser instead of the app: paste it here.
    var pasted by androidx.compose.runtime.remember { mutableStateOf("") }
    OutlinedTextField(
        value = pasted,
        onValueChange = { pasted = it },
        label = { Text(stringResource(R.string.account_verify_paste_label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
    TextButton(onClick = { viewModel.confirmPastedLink(pasted); pasted = "" }, enabled = !form.busy && pasted.isNotBlank()) {
        Text(stringResource(R.string.account_verify_paste_action), color = ZuzuColors.ElectricBlueBright)
    }
    TextButton(onClick = viewModel::backToForm, enabled = !form.busy) {
        Text(stringResource(R.string.account_verify_back), color = ZuzuColors.ElectricBlueBright)
    }
}

/** Opens the website's "reset your password" page (it e-mails a reset link). */
@Composable
private fun ForgotPasswordButton(enabled: Boolean) {
    val uriHandler = LocalUriHandler.current
    TextButton(
        onClick = { runCatching { uriHandler.openUri("${BuildConfig.WEB_BASE_URL}/reset-password") } },
        enabled = enabled,
    ) {
        Text(stringResource(R.string.account_forgot_password), color = ZuzuColors.ElectricBlueBright)
    }
}

@Composable
private fun ResultContent(outcome: EmailVerificationOutcome, form: AccountFormState, viewModel: AccountViewModel) {
    val body = when (outcome) {
        EmailVerificationOutcome.Verified -> R.string.account_verified_body
        EmailVerificationOutcome.InvalidLink -> R.string.account_verify_invalid_body
        EmailVerificationOutcome.Network -> R.string.account_verify_network_body
        EmailVerificationOutcome.RateLimited -> R.string.account_verify_rate_limited_body
        EmailVerificationOutcome.Failed -> R.string.account_verify_error_body
    }
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = if (outcome == EmailVerificationOutcome.Verified) MaterialTheme.colorScheme.onBackground else ZuzuColors.Warning)
    form.error?.let { Text(stringResource(errorText(it)), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    Button(
        onClick = if (outcome == EmailVerificationOutcome.Verified) viewModel::signInAfterVerification else viewModel::backToForm,
        enabled = !form.busy,
        colors = ButtonDefaults.buttonColors(containerColor = ZuzuColors.ElectricBlue),
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) {
        Text(stringResource(if (form.busy) R.string.account_working else if (outcome == EmailVerificationOutcome.Verified) R.string.account_sign_in else R.string.account_verify_back))
    }
}
