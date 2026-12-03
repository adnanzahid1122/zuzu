package com.example.zuzuvpn.delivery

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/**
 * The e-mail verification link the backend sends:
 *
 *     <PUBLIC_WEB_BASE_URL>/verify-email#token=zev_<43 base64url characters>
 *
 * The token is in the URL fragment, so it is never sent to a web server by a browser. This
 * parser only accepts the configured https origin and path; anything else is not a Zuzu link.
 */
object VerificationLink {
    const val PATH = "/verify-email"
    private val TOKEN = Regex("^zev_[A-Za-z0-9_-]{43}$")

    /** What an opened link contains. Never carries more than the token. */
    sealed interface Parsed {
        data class Token(val value: String) : Parsed {
            override fun toString() = "Token(<redacted>)"
        }

        /** A Zuzu verification link without a usable token (cut off, edited or missing). */
        data object Malformed : Parsed
    }

    /**
     * [link] is the full URL; [webBase] is the configured origin (e.g. https://api.gorabbit.net).
     * Returns null when the URL is not a Zuzu verification link at all.
     */
    fun parse(link: String?, webBase: String): Parsed? {
        if (link.isNullOrBlank()) return null
        val uri = try {
            URI(link.trim())
        } catch (e: URISyntaxException) {
            return null
        }
        val base = try {
            URI(webBase)
        } catch (e: URISyntaxException) {
            return null
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.host == null || !uri.host.equals(base.host, ignoreCase = true)) return null
        if (uri.port != base.port) return null
        if (uri.rawPath?.trimEnd('/') != PATH) return null
        val fragment = uri.rawFragment ?: return Parsed.Malformed
        val raw = fragment.split('&').firstNotNullOfOrNull { part ->
            val eq = part.indexOf('=')
            if (eq > 0 && part.substring(0, eq) == "token") part.substring(eq + 1) else null
        } ?: return Parsed.Malformed
        val token = try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (e: IllegalArgumentException) {
            return Parsed.Malformed
        }
        return if (TOKEN.matches(token)) Parsed.Token(token) else Parsed.Malformed
    }
}

/**
 * Hands a verification link opened by the system (App Link) from MainActivity to the account
 * screen. Memory only; the screen takes it exactly once.
 */
class IncomingVerificationLinks {
    private val mutable = MutableStateFlow<VerificationLink.Parsed?>(null)
    val pending: StateFlow<VerificationLink.Parsed?> = mutable.asStateFlow()

    fun offer(link: VerificationLink.Parsed) {
        mutable.value = link
    }

    /** Returns the pending link and forgets it. */
    fun take(): VerificationLink.Parsed? = mutable.getAndSetNull()

    private fun MutableStateFlow<VerificationLink.Parsed?>.getAndSetNull(): VerificationLink.Parsed? {
        while (true) {
            val current = value ?: return null
            if (compareAndSet(current, null)) return current
        }
    }
}
