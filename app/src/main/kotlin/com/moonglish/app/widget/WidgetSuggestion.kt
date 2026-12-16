package com.moonglish.app.widget

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.reminder.ReminderRules
import com.moonglish.app.data.reminder.ReminderState
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.time.LocalDate

/**
 * A marca de que a sugestão do widget já apareceu na S-11 (spec adicionar-widget, H3 e seção 6b): só no aparelho,
 * sem dado pessoal. Sai na exclusão da conta com os outros arquivos locais.
 */
interface WidgetSuggestionStore {
    /** Se a sugestão já apareceu; nulo quando o arquivo não pôde ser lido. */
    suspend fun shown(): Boolean?

    suspend fun markShown()
}

/**
 * [WidgetSuggestionStore] no DataStore (`files/datastore/widget_suggestion.preferences_pb`), fora do backup como os
 * outros arquivos da pasta `datastore/` (backup_rules e data_extraction_rules).
 */
class DataStoreWidgetSuggestionStore(
    private val dataStore: DataStore<Preferences>,
) : WidgetSuggestionStore {
    private val key = booleanPreferencesKey(KEY_SHOWN)

    override suspend fun shown(): Boolean? =
        try {
            dataStore.data.first()[key] == true
        } catch (unreadable: IOException) {
            null
        }

    override suspend fun markShown() {
        try {
            dataStore.edit { it[key] = true }
        } catch (unwritable: IOException) {
            // Fica marcada só na memória deste processo: no pior caso, a sugestão aparece mais uma vez.
        }
    }

    companion object {
        const val FILE_NAME = "widget_suggestion"
        private const val KEY_SHOWN = "shown"
    }
}

/**
 * Quando a sugestão do widget aparece na S-11 (spec adicionar-widget, H3; estados.md seção 6): uma vez só, depois de
 * uma vitória, e nunca junto de um convite do lembrete.
 */
object WidgetSuggestionRules {
    /**
     * O lembrete convida hoje ([today]), na regra de um convite por dia (P3): o card "Ativar lembrete" abriu numa S-11
     * de hoje, ou a oferta única do lembrete aparece (ou já apareceu) hoje na página "Meta do dia cumprida". As regras
     * do lembrete ([ReminderRules]) não mudam: a sugestão do widget é que espera outro dia.
     */
    fun reminderInviteToday(
        reminder: ReminderState,
        today: LocalDate,
    ): Boolean = reminder.cardOn == today.toString() || ReminderRules.reofferVisible(reminder, today)

    /**
     * A S-11 que acabou de aparecer mostra a sugestão: todas as condições juntas.
     * 1. Esta conclusão cumpriu a meta do dia ([DailyGoalOutcome.metNow]).
     * 2. O aluno não tem widget do Moonglish na tela ([hasWidget]).
     * 3. A sugestão nunca apareceu ([shownBefore] falso; sem a marca lida, não aparece).
     * 4. Sem convite do lembrete hoje: nem o card nesta S-11 ([DailyGoalOutcome.reminderOffer]) nem outro
     *    ([reminderInviteToday]) (P3).
     * 5. Não é a primeira lição do app ([firstLesson]) (P4).
     */
    fun showsOnS11(
        goal: DailyGoalOutcome?,
        firstLesson: Boolean,
        hasWidget: Boolean,
        shownBefore: Boolean?,
        reminder: ReminderState,
        today: LocalDate,
    ): Boolean =
        goal?.metNow == true &&
            !hasWidget &&
            shownBefore == false &&
            goal.reminderOffer == null &&
            !reminderInviteToday(reminder, today) &&
            !firstLesson
}
