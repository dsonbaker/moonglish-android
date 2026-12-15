package com.moonglish.app.data.support

import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.BuildConfig
import com.moonglish.app.MainActivity
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.config.MinAppVersionGate
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.widget.WidgetLaunch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * O rascunho da S-24 ligado à [MainActivity] de verdade (F1; revisão de padrões Android, achados 1 e 2):
 * - a recriação (rotação, tema, fonte) mantém o rascunho. Prova também a ordem no `onCreate`: o `bindTo` depois do
 *   `super.onCreate` (antes dele, ler o estado restaurado lança exceção na recriação);
 * - uma segunda instância empilhada sem estado salvo (o app abriu pelo widget com a meta e o aluno tocou no ícone)
 *   não apaga o rascunho, nem quando ela termina com a de baixo viva;
 * - a Activity que termina de verdade (finish), sendo a última viva, apaga.
 *
 * O processo do Robolectric é um só por teste: o [SupportDrafts] do AppContainer começa vazio em cada um.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
class SupportDraftActivityTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val application = context as MoonglishApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val drafts get() = application.container.supportDrafts

    private val draft = SupportDraft(SupportSubject.HELP, MESSAGE, EMAIL)

    /** O toque no widget com a meta: a tarefa nasce com uma intenção que não é a do ícone. */
    private val fromWidget =
        Intent(context, MainActivity::class.java)
            .setAction(WidgetLaunch.ACTION_OPEN_TODAY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** O toque no ícone do app. */
    private val fromLauncher =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    @Before
    fun setUp() {
        // Sem rede: a regra da versão mínima não bloqueia (S-28 fora da tela).
        application.minAppVersion = MinAppVersionGate(BuildConfig.VERSION_CODE, scope) { ApiResult.Failure(ApiError.Network) }
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun recreatingTheActivityKeepsTheDraft() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drafts.keep(draft)
            var before: MainActivity? = null
            scenario.onActivity { before = it }

            scenario.recreate()

            scenario.onActivity { assertNotSame("a Activity foi recriada", before, it) }
            assertEquals(draft, drafts.read())
        }
    }

    @Test
    fun aSecondInstanceStackedOnTheSameTaskDoesNotClearTheDraft() {
        ActivityScenario.launch<MainActivity>(fromWidget).use { below ->
            drafts.keep(draft)

            ActivityScenario.launch<MainActivity>(fromLauncher).use { above ->
                var stacked: MainActivity? = null
                above.onActivity { stacked = it }
                below.onActivity { assertNotSame("outra instância, por cima da primeira", it, stacked) }
                assertEquals("a instância nova, sem estado salvo, não apaga", draft, drafts.read())

                above.onActivity { it.finish() }
                above.moveToState(Lifecycle.State.DESTROYED)
            }

            assertEquals("a de cima terminou, mas a de baixo segue viva", draft, drafts.read())
            assertTrue("a de baixo continua viva", below.state.isAtLeast(Lifecycle.State.CREATED))
        }
    }

    @Test
    fun theActivityThatReallyFinishesClearsTheDraft() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        drafts.keep(draft)
        var finishing = false

        scenario.onActivity {
            it.finish()
            finishing = it.isFinishing
        }
        scenario.moveToState(Lifecycle.State.DESTROYED)

        assertTrue(finishing)
        assertNull(drafts.read())
        scenario.close()
    }

    private companion object {
        const val MESSAGE = "O áudio da lição 12 não toca."
        const val EMAIL = "ana.souza@exemplo.com"
    }
}
