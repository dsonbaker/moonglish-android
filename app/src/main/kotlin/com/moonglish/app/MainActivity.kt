package com.moonglish.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.navigation.MoonglishApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Splash do sistema (S-01). Nada a esperar aqui, então ela sai no primeiro quadro.
        installSplashScreen()
        // A faixa de navegação do sistema fica sobre a barra de abas, escura em todas as abas e nos
        // dois temas (P37a): ícones claros e sem o véu de contraste do sistema por cima. A barra de
        // status segue o conteúdo (MoonglishApp).
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setContent {
            MoonglishTheme {
                MoonglishApp(privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL)
            }
        }
    }
}
