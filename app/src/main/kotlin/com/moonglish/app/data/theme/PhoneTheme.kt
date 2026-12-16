package com.moonglish.app.data.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import java.time.LocalTime

/**
 * O tema do celular, para o que segue o celular dentro do app mesmo com outra escolha na Conta: a prévia do widget na
 * folha S-42 (spec tema-do-app, O7), que mostra o widget como a launcher vai desenhar (R1.3).
 *
 * Com "Igual ao celular", ou abaixo do Android 12, a configuração do app é a do celular ([configDark] em [isDark]). Com
 * "Claro" ou "Escuro" no Android 12+, o [SystemAppNightMode] sobrescreve a configuração do app inteiro, e o tema do
 * celular vem do `UiModeManager`: escuro ligado, desligado ou num horário programado. No automático do pôr do sol, que
 * não tem horário que o app possa ler, fica a configuração do app (a escolha da Conta).
 */
class PhoneTheme(
    context: Context,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val now: () -> LocalTime = LocalTime::now,
) {
    private val uiModes = context.applicationContext.getSystemService(UiModeManager::class.java)

    /** O app pede ao sistema o modo só dele (Android 12+, [SystemAppNightMode]). [sdkInt] só muda nos testes. */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    private val perAppNightMode: Boolean = sdkInt >= Build.VERSION_CODES.S

    /** O celular está no escuro, com o app em [theme] e a configuração do app escura ou não ([configDark]). */
    fun isDark(
        theme: AppTheme,
        configDark: Boolean,
    ): Boolean {
        if (theme == AppTheme.SYSTEM || !perAppNightMode || uiModes == null) return configDark
        return when (uiModes.nightMode) {
            UiModeManager.MODE_NIGHT_YES -> true
            UiModeManager.MODE_NIGHT_NO -> false
            UiModeManager.MODE_NIGHT_CUSTOM ->
                inSchedule(start = uiModes.customNightModeStart, end = uiModes.customNightModeEnd, time = now())
            else -> configDark
        }
    }

    companion object {
        /** [time] está no horário programado do escuro, de [start] até [end], que pode passar da meia-noite. */
        fun inSchedule(
            start: LocalTime,
            end: LocalTime,
            time: LocalTime,
        ): Boolean = if (start < end) time >= start && time < end else time >= start || time < end
    }
}
