package com.moonglish.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.navigation.MoonglishApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Splash do sistema (S-01). Nada a esperar aqui, então ela sai no primeiro quadro.
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MoonglishTheme {
                MoonglishApp(privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL)
            }
        }
    }
}
