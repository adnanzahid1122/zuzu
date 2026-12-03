package com.example.zuzuvpn

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.zuzuvpn.delivery.VerificationLink
import com.example.zuzuvpn.ui.ZuzuApp
import com.example.zuzuvpn.ui.splash.ZuzuSplashExit
import com.example.zuzuvpn.ui.theme.ZuzuTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before super.onCreate(): shows Theme.Zuzu.Starting, then switches to Theme.Zuzu.
        // No setKeepOnScreenCondition: the splash leaves as soon as the first frame is ready.
        val splashScreen = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        splashScreen.setOnExitAnimationListener(ZuzuSplashExit::play)
        // A recreated activity (rotation, process restore) gets the same intent again: handle it only once.
        if (savedInstanceState == null) handleVerificationLink(intent)
        setContent {
            ZuzuTheme {
                ZuzuApp()
            }
        }
    }

    /** singleTop: a link opened while the app is in front arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleVerificationLink(intent)
    }

    /**
     * Passes an opened e-mail verification link (App Link) to the account screen and removes it
     * from the intent, so it is never processed twice. The URL and token are never logged.
     */
    private fun handleVerificationLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val parsed = VerificationLink.parse(intent.dataString, BuildConfig.WEB_BASE_URL) ?: return
        (application as ZuzuApplication).container.verificationLinks.offer(parsed)
        intent.data = null
        setIntent(intent)
    }
}
