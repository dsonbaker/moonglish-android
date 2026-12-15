package com.moonglish.app.data.support

import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.account.AccountDeletionMarker
import com.moonglish.app.data.account.DeviceData
import com.moonglish.app.data.account.LocalDataWipe
import com.moonglish.app.feature.support.SupportOrigin
import com.moonglish.app.feature.support.SupportStatus
import com.moonglish.app.feature.support.SupportUiState
import com.moonglish.app.feature.support.SupportViewModel
import com.moonglish.app.testing.FakeSupportSender
import com.moonglish.app.testing.MainDispatcherRule
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/**
 * O rascunho da S-24 só com o app aberto (P7 A; F1 da spec de telas da loja; estados.md, S-24 "Comportamento"):
 * - sair da S-24 e voltar no mesmo processo: o rascunho volta;
 * - o sistema encerra o processo em segundo plano: o rascunho volta pelo estado salvo da Activity, num processo novo;
 * - o aluno fecha o app (a última Activity termina de verdade): o formulário abre vazio na próxima abertura;
 * - uma segunda Activity empilhada sem estado salvo, com a primeira viva: o rascunho fica;
 * - o 201 e a exclusão da conta apagam o rascunho da memória e do estado salvo.
 *
 * Cada [Process] é um processo do app (um [SupportDrafts] novo, como o do AppContainer) e cada [Activity] é uma
 * MainActivity com o registro de estado salvo de verdade do AndroidX. O estado salvo passa por um `Parcel`, como no
 * caminho até o sistema e de volta.
 */
@RunWith(AndroidJUnit4::class)
class SupportDraftsTest {
    @get:Rule
    val mainRule = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val sender = FakeSupportSender()

    /** Um processo do app: o rascunho em memória, um por processo. */
    private class Process {
        val drafts = SupportDrafts()

        /** A Activity sobe neste processo, com o [saved] que o sistema devolveu (`null` = abertura nova). */
        fun open(saved: Bundle? = null): Activity = Activity(saved).also { drafts.bindTo(it.savedStateRegistry) }

        /** O `onDestroy` da Activity: [finishing] é o fim de verdade; `false` é uma recriação. */
        fun destroy(finishing: Boolean) = drafts.unbind(finishing)
    }

    /** O dono do estado salvo, como a MainActivity: restaura no onCreate e salva quando o sistema pede. */
    private class Activity(
        saved: Bundle?,
    ) : SavedStateRegistryOwner {
        private val controller = SavedStateRegistryController.create(this)
        private val lifecycleRegistry = LifecycleRegistry(this)

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

        init {
            controller.performAttach()
            controller.performRestore(saved)
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }

        /** O `onSaveInstanceState`: o pacote vai para o sistema e volta (passando por um `Parcel`). */
        fun saveInstanceState(): Bundle {
            val out = Bundle()
            controller.performSave(out)
            val parcel = Parcel.obtain()
            return try {
                parcel.writeBundle(out)
                parcel.setDataPosition(0)
                requireNotNull(parcel.readBundle(SupportDraftsTest::class.java.classLoader))
            } finally {
                parcel.recycle()
            }
        }
    }

    private fun viewModel(drafts: SupportDraftKeeper) = SupportViewModel(sender = sender, drafts = drafts)

    @Test
    fun leavingTheSupportScreenAndComingBackInTheSameProcessBringsTheDraftBack() =
        runTest(mainRule.testDispatcher) {
            val process = Process()
            process.open()
            val vm = viewModel(process.drafts)
            vm.open(SupportOrigin.HELP)
            vm.onMessageChange(MESSAGE)
            vm.onEmailChange(EMAIL)

            // Sair sem diálogo e voltar: a mesma tela mostra o texto.
            assertTrue(vm.onLeave())
            vm.open(SupportOrigin.HELP)
            assertEquals(MESSAGE, vm.uiState.message)
            assertEquals(EMAIL, vm.uiState.email)

            // Um ViewModel novo no mesmo processo (a Activity recriada, por exemplo) também acha o rascunho.
            val next = viewModel(process.drafts)
            assertEquals(SupportUiState(subject = SupportSubject.HELP, message = MESSAGE, email = EMAIL), next.uiState)
        }

    @Test
    fun afterTheSystemKillsTheProcessInTheBackgroundTheDraftComesBackFromTheSavedState() =
        runTest(mainRule.testDispatcher) {
            val first = Process()
            val activity = first.open()
            val vm = viewModel(first.drafts)
            vm.open(SupportOrigin.MY_DATA)
            vm.onMessageChange(MESSAGE)
            vm.onEmailChange(EMAIL)

            // O app vai para o segundo plano (estado salvo) e o sistema encerra o processo.
            val saved = activity.saveInstanceState()

            // O processo novo não tem nada na memória; a Activity volta com o estado salvo.
            val second = Process()
            assertNull(second.drafts.read())
            second.open(saved)

            assertEquals(SupportDraft(SupportSubject.MY_DATA, MESSAGE, EMAIL), second.drafts.read())
            val restored = viewModel(second.drafts)
            assertEquals(SupportUiState(subject = SupportSubject.MY_DATA, message = MESSAGE, email = EMAIL), restored.uiState)
        }

    @Test
    fun aFreshStartWithoutSavedStateShowsAnEmptyForm() =
        runTest(mainRule.testDispatcher) {
            // O aluno fecha o app (a Activity termina de verdade) e o processo continua vivo: o rascunho some, e a
            // próxima abertura vem sem estado salvo.
            val process = Process()
            process.open()
            process.drafts.keep(SupportDraft(SupportSubject.OTHER, MESSAGE, EMAIL))

            process.destroy(finishing = true)
            assertNull(process.drafts.read())
            process.open(saved = null)

            assertNull(process.drafts.read())
            assertEquals(SupportUiState(), viewModel(process.drafts).uiState)

            // O processo também acabou: abertura nova, num processo novo, também vazia.
            val next = Process()
            next.open(saved = null)
            assertEquals(SupportUiState(), viewModel(next.drafts).uiState)
        }

    @Test
    fun aSecondActivityStackedOnTopOfALiveOneKeepsTheDraft() {
        // O app abriu pela notificação; o aluno vai à tela inicial e toca no ícone: outra instância, sem estado salvo.
        val process = Process()
        process.open()
        val draft = SupportDraft(SupportSubject.HELP, MESSAGE, EMAIL)
        process.drafts.keep(draft)

        process.open(saved = null)
        assertEquals(draft, process.drafts.read())

        // A de cima termina (voltar): a de baixo continua viva, o app continua aberto.
        process.destroy(finishing = true)
        assertEquals(draft, process.drafts.read())

        // A última termina: o aluno fechou o app.
        process.destroy(finishing = true)
        assertNull(process.drafts.read())
    }

    @Test
    fun aDestroyForRecreationKeepsTheDraft() {
        val process = Process()
        val activity = process.open()
        val draft = SupportDraft(SupportSubject.OTHER, MESSAGE, "")
        process.drafts.keep(draft)

        val saved = activity.saveInstanceState()
        process.destroy(finishing = false)
        process.open(saved)

        assertEquals(draft, process.drafts.read())
    }

    @Test
    fun aRecreatedActivityInTheSameProcessKeepsWhatIsInMemory() =
        runTest(mainRule.testDispatcher) {
            val process = Process()
            val activity = process.open()
            process.drafts.keep(SupportDraft(SupportSubject.HELP, MESSAGE, ""))

            // Rotação: o estado é salvo e, antes de a Activity nova subir, o 201 chega e apaga o rascunho.
            val saved = activity.saveInstanceState()
            process.drafts.clear()
            process.open(saved)

            assertNull("o estado salvo não traz de volta o rascunho enviado", process.drafts.read())
        }

    @Test
    fun theDraftIsClearedAfterThe201AndTheSavedStateNoLongerHasIt() =
        runTest(mainRule.testDispatcher) {
            val first = Process()
            val activity = first.open()
            val vm = viewModel(first.drafts)
            vm.open(SupportOrigin.HELP)
            vm.onMessageChange(MESSAGE)
            vm.onEmailChange(EMAIL)

            vm.onSend()
            runCurrent()

            assertEquals(SupportStatus.Sent(SupportSubject.HELP, EMAIL), vm.uiState.status)
            assertNull(first.drafts.read())
            val second = Process()
            second.open(activity.saveInstanceState())
            assertNull(second.drafts.read())
            assertEquals(SupportUiState(), viewModel(second.drafts).uiState)
        }

    @Test
    fun theAccountDeletionClearsTheDraftFromMemoryAndFromTheSavedState() =
        runTest(mainRule.testDispatcher) {
            val first = Process()
            val activity = first.open()
            first.drafts.keep(SupportDraft(SupportSubject.MY_DATA, "Quero uma cópia", EMAIL))

            LocalDataWipe(
                marker = AccountDeletionMarker(File(folder.root, "marca")),
                stopBackgroundWork = {},
                forgetSupportDraft = first.drafts::clear,
                analytics = {},
                dataStores = emptyList(),
                device =
                    object : DeviceData {
                        override fun erase(keep: File) = Unit
                    },
                redrawWidget = {},
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            ).wipe()

            assertNull(first.drafts.read())
            // O sistema encerra o processo antes do recomeço: o estado salvo não traz o rascunho de volta.
            val second = Process()
            second.open(activity.saveInstanceState())
            assertNull(second.drafts.read())
        }

    @Test
    fun anEmptyDraftIsNotKept() {
        val drafts = SupportDrafts()
        drafts.keep(SupportDraft(SupportSubject.HELP, "A", ""))

        drafts.keep(SupportDraft(SupportSubject.OTHER, "", ""))

        assertNull(drafts.read())
    }

    @Test
    fun theDraftTextAndEmailNeverShowInToString() {
        val printed = SupportDraft(SupportSubject.HELP, MESSAGE, EMAIL).toString()

        assertFalse(printed, MESSAGE in printed)
        assertFalse(printed, EMAIL in printed)
    }

    private companion object {
        const val MESSAGE = "O áudio da lição 12 não toca."
        const val EMAIL = "ana.souza@exemplo.com"
    }
}
