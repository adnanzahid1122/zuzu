package com.example.zuzuvpn.delivery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class VerificationLinkTest {
    private val base = "https://api.gorabbit.net"
    private val token = "zev_" + "a1B2-_".repeat(7) + "x"

    private fun parse(link: String?) = VerificationLink.parse(link, base)

    @Test fun `the backend's link yields its token`() {
        assertEquals(43, token.removePrefix("zev_").length)
        assertEquals(VerificationLink.Parsed.Token(token), parse("$base/verify-email#token=$token"))
        // The backend encodes the token with encodeURIComponent; base64url needs no escaping, but escaped forms decode.
        assertEquals(VerificationLink.Parsed.Token(token), parse("$base/verify-email#token=${token.replace("_", "%5F")}"))
        assertEquals(VerificationLink.Parsed.Token(token), parse("HTTPS://API.GORABBIT.NET/verify-email/#token=$token"))
        assertEquals(VerificationLink.Parsed.Token(token), parse("$base/verify-email?utm=x#other=1&token=$token"))
    }

    @Test fun `links of other sites, schemes and paths are ignored`() {
        assertNull(parse("https://evil.example/verify-email#token=$token"))
        assertNull(parse("https://api.gorabbit.net.evil.example/verify-email#token=$token"))
        assertNull(parse("http://api.gorabbit.net/verify-email#token=$token"))
        assertNull(parse("https://api.gorabbit.net:8443/verify-email#token=$token"))
        assertNull(parse("https://api.gorabbit.net/reset-password#token=zpr_" + "a".repeat(43)))
        assertNull(parse("https://api.gorabbit.net/confirm-email#token=zec_" + "a".repeat(43)))
        assertNull(parse("zuzu://verify-email#token=$token"))
        assertNull(parse(null))
        assertNull(parse(""))
        assertNull(parse("not a url at all %%%"))
    }

    @Test fun `missing, cut off, foreign and oversized tokens are malformed`() {
        val malformed = VerificationLink.Parsed.Malformed
        assertEquals(malformed, parse("$base/verify-email"))
        assertEquals(malformed, parse("$base/verify-email#"))
        assertEquals(malformed, parse("$base/verify-email#token="))
        assertEquals(malformed, parse("$base/verify-email#token=${token.dropLast(5)}"))
        assertEquals(malformed, parse("$base/verify-email#token=${token}AAAA"))
        assertEquals(malformed, parse("$base/verify-email#token=zpr_" + "a".repeat(43)))
        assertEquals(malformed, parse("$base/verify-email#token=zev_" + "a".repeat(42) + "!"))
        // The token belongs in the fragment: a query parameter is never read.
        assertEquals(malformed, parse("$base/verify-email?token=$token"))
    }

    @Test fun `the token is redacted from logs`() {
        assertFalse(VerificationLink.Parsed.Token(token).toString().contains(token))
    }

    @Test fun `an opened link is handed over exactly once`() {
        val links = IncomingVerificationLinks()
        assertNull(links.take())
        links.offer(VerificationLink.Parsed.Token(token))
        assertEquals(VerificationLink.Parsed.Token(token), links.pending.value)
        assertEquals(VerificationLink.Parsed.Token(token), links.take())
        assertNull(links.take())
        assertNull(links.pending.value)
    }
}
