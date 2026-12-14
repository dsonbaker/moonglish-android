// Arquivo gerado por ./gradlew :app:generateDesignTokens a partir de design/tokens do hub.
// Não edite à mão: mude o token no hub e gere de novo (veja o README).
package com.moonglish.app.designsystem.generated

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle

/** Escala tipográfica padrão do Material 3 (em sp, acompanha a fonte do sistema). Sem tamanho fixo. */
val MoonglishM3Typography: Typography = Typography()

/** Papéis de tipografia do Moonglish (token typography.*) mapeados para a escala M3. */
object MoonglishTypography {
    val screenTitle: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineMedium
    val sectionTitle: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleMedium
    val itemTitle: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleMedium
    val body: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.bodyLarge
    val supporting: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.bodyMedium
    val label: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelLarge
    val displayNumber: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.displayLarge
}
