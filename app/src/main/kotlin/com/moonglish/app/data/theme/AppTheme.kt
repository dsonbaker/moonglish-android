package com.moonglish.app.data.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.StringRes
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.io.IOException

/**
 * O tema do app escolhido na Conta (spec tema-do-app, H1 e R1.1), na ordem da folha. [stored] é o que fica no aparelho;
 * [label] é o nome na Conta e na folha. Vale só para o app: o widget (S-41) e as notificações seguem o celular (R1.3).
 */
enum class AppTheme(
    val stored: String,
    @param:StringRes val label: Int,
) {
    SYSTEM("system", R.string.account_theme_system),
    LIGHT("light", R.string.account_theme_light),
    DARK("dark", R.string.account_theme_dark),
    ;

    /** O app fica escuro? "Igual ao celular" segue [systemDark]; "Claro" e "Escuro" não olham o celular. */
    fun isDark(systemDark: Boolean): Boolean =
        when (this) {
            SYSTEM -> systemDark
            LIGHT -> false
            DARK -> true
        }

    companion object {
        /** O tema de quem nunca escolheu: igual ao celular, como antes da escolha existir (R1.1). */
        val DEFAULT: AppTheme = SYSTEM

        /** O tema guardado; sem nada guardado, ou com um valor que o app não conhece, o padrão. */
        fun fromStored(value: String?): AppTheme = entries.firstOrNull { it.stored == value } ?: DEFAULT
    }
}

/**
 * Onde fica o tema escolhido: só no aparelho (R1.4), sem dado pessoal. Não vai para o servidor nem para a análise de uso
 * (R1.5), fica fora do backup (a pasta `datastore/` inteira, `backup_rules.xml` e `data_extraction_rules.xml`) e sai na
 * exclusão da conta com os outros DataStores (S-27).
 */
interface AppThemeStore {
    /** O tema escolhido, ou [AppTheme.DEFAULT] enquanto nada foi escolhido. Não termina num erro de leitura. */
    val theme: Flow<AppTheme>

    /** Guarda a escolha. Lança [IOException] se não gravar. */
    suspend fun select(theme: AppTheme)
}

/**
 * O tema num arquivo do DataStore próprio (`files/datastore/app_theme.preferences_pb`), uma chave com o valor guardado.
 * Como o do avatar: criado com [CORRUPTION_HANDLER] (arquivo ilegível vira arquivo vazio, "Igual ao celular", e a troca
 * seguinte grava); uma falha de leitura tenta de novo [READ_RETRIES] vezes e, se continuar, mostra o padrão sem encerrar
 * o fluxo de quem lê, que volta a ler na próxima troca.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreAppThemeStore(
    private val dataStore: DataStore<Preferences>,
) : AppThemeStore {
    /** Conta as trocas: cada uma lê o arquivo de novo, mesmo depois de uma leitura que falhou. */
    private val choices = MutableStateFlow(0)

    override val theme: Flow<AppTheme> =
        choices
            .flatMapLatest {
                dataStore.data
                    .map { prefs -> AppTheme.fromStored(prefs[THEME]) }
                    .retry(READ_RETRIES) { error -> error is IOException }
                    .catch { error -> if (error is IOException) emit(AppTheme.DEFAULT) else throw error }
            }.distinctUntilChanged()

    override suspend fun select(theme: AppTheme) {
        try {
            dataStore.edit { it[THEME] = theme.stored }
        } finally {
            choices.update { it + 1 }
        }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "app_theme"

        /** Arquivo ilegível: começa vazio ("Igual ao celular") em vez de falhar toda leitura e toda troca. */
        val CORRUPTION_HANDLER: ReplaceFileCorruptionHandler<Preferences> = ReplaceFileCorruptionHandler { emptyPreferences() }

        /** Novas tentativas depois de uma falha de leitura, antes de mostrar o padrão. */
        const val READ_RETRIES = 2L

        private val THEME = stringPreferencesKey("app_theme")
    }
}

/**
 * O tema para a raiz do app: `null` até o arquivo ser lido, depois o guardado e cada troca. A cada valor, [nightMode]
 * avisa o sistema (na abertura, para alinhar o que ele guardou; a cada troca, para a próxima abertura).
 */
fun AppThemeStore.appliedTo(
    nightMode: AppNightMode,
    scope: CoroutineScope,
): StateFlow<AppTheme?> = theme.onEach(nightMode::apply).stateIn(scope, SharingStarted.Eagerly, null)

/**
 * Avisa o sistema do tema do app, para a abertura (a splash e a janela, antes do primeiro quadro do Compose) já sair no
 * tema escolhido, sem piscar o do celular (spec tema-do-app, seção 11).
 */
fun interface AppNightMode {
    fun apply(theme: AppTheme)
}

/**
 * No Android 12+ (API 31), `UiModeManager.setApplicationNightMode`: o sistema guarda o modo só deste app e abre a
 * próxima janela nele. "Igual ao celular" é `MODE_NIGHT_AUTO` (sem sobrescrever o celular); "Claro", `MODE_NIGHT_NO`;
 * "Escuro", `MODE_NIGHT_YES`. Vale para a configuração do processo e das Activities do app, não para o widget, que o
 * launcher desenha com a configuração dele (R1.3).
 *
 * Abaixo do Android 12 não há equivalente sem AppCompat: nada a fazer aqui. O Compose troca o tema na hora do mesmo
 * jeito, e a splash (mesmo vermelho da marca nos dois temas) fica na frente até a escolha ser lida.
 */
class SystemAppNightMode(
    context: Context,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) : AppNightMode {
    private val context = context.applicationContext

    /** O aparelho tem o modo por app (Android 12+). [sdkInt] só muda nos testes. */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    private val perAppNightMode: Boolean = sdkInt >= Build.VERSION_CODES.S

    override fun apply(theme: AppTheme) {
        if (!perAppNightMode) return
        val uiModes = context.getSystemService(UiModeManager::class.java) ?: return
        uiModes.setApplicationNightMode(theme.nightMode())
    }

    companion object {
        /** O modo do `UiModeManager` para cada tema. */
        fun AppTheme.nightMode(): Int =
            when (this) {
                AppTheme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                AppTheme.LIGHT -> UiModeManager.MODE_NIGHT_NO
                AppTheme.DARK -> UiModeManager.MODE_NIGHT_YES
            }
    }
}
