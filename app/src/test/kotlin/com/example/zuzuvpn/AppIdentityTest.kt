package com.example.zuzuvpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Release identity of the app (gradle.properties: appPackageName, appVersionCode, appVersionName). */
class AppIdentityTest {
    private val debug = BuildConfig.BUILD_TYPE == "debug"

    @Test fun `application id is the production id`() {
        assertEquals(if (debug) "net.gorabbit.zuzu.debug" else "net.gorabbit.zuzu", BuildConfig.APPLICATION_ID)
    }

    @Test fun `version is 0_1_0 with code 1`() {
        assertEquals(1, BuildConfig.VERSION_CODE)
        assertEquals(if (debug) "0.1.0-debug" else "0.1.0", BuildConfig.VERSION_NAME)
    }

    @Test fun `e-mailed links and the API use https`() {
        assertTrue(BuildConfig.WEB_BASE_URL.startsWith("https://"))
        assertTrue(BuildConfig.API_BASE_URL.startsWith("https://"))
    }
}
