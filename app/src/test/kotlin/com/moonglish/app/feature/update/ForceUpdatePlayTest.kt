package com.moonglish.app.feature.update

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.google.android.play.core.install.model.AppUpdateType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * A Play de verdade atrás de [PlayUpdates] (telas da loja 05, critério C2): o In-App Updates imediato pelo
 * [FakeAppUpdateManager] da própria biblioteca da Play; a página do app pelo app da Play (`market://`) e no navegador,
 * e `false` quando nada no celular abre.
 */
@RunWith(AndroidJUnit4::class)
class ForceUpdatePlayTest {
    private lateinit var activity: ComponentActivity
    private lateinit var launcher: ActivityResultLauncher<IntentSenderRequest>
    private val packageName = ApplicationProvider.getApplicationContext<android.content.Context>().packageName

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        launcher = activity.activityResultRegistry.register("update", ActivityResultContracts.StartIntentSenderForResult()) { }
    }

    private fun play(manager: () -> AppUpdateManager = { FakeAppUpdateManager(activity) }) = PlayStoreUpdates(activity, launcher, manager)

    @Test
    fun withAnImmediateUpdateAvailableThePlayUpdateScreenOpens() =
        runTest {
            val manager = FakeAppUpdateManager(activity).apply { setUpdateAvailable(VERSION_ON_PLAY, AppUpdateType.IMMEDIATE) }

            assertTrue(play { manager }.startImmediateUpdate())

            assertTrue(manager.isImmediateFlowVisible)
            assertEquals(AppUpdateType.IMMEDIATE, manager.typeForUpdateInProgress)
            // Fechada sem atualizar, a Play some e a S-28 (que nunca saiu de baixo dela) fica na tela.
            manager.userRejectsUpdate()
            assertFalse(manager.isImmediateFlowVisible)
            // O mesmo "Atualizar" abre a Play de novo.
            assertTrue(play { manager }.startImmediateUpdate())
            assertTrue(manager.isImmediateFlowVisible)
        }

    @Test
    fun withoutAnUpdateOnThePlayTheImmediateUpdateIsNotAvailable() =
        runTest {
            val manager = FakeAppUpdateManager(activity).apply { setUpdateNotAvailable() }

            assertFalse(play { manager }.startImmediateUpdate())
            assertFalse(manager.isImmediateFlowVisible)
        }

    @Test
    fun withOnlyAFlexibleUpdateTheImmediateUpdateIsNotAvailable() =
        runTest {
            val manager = FakeAppUpdateManager(activity).apply { setUpdateAvailable(VERSION_ON_PLAY, AppUpdateType.FLEXIBLE) }

            assertFalse(play { manager }.startImmediateUpdate())
        }

    @Test
    fun anAppNotInstalledFromThePlayFallsBackInsteadOfCrashing() =
        runTest {
            // O build de debug: a Play responde com erro (ou nem há Play) e o "Atualizar" segue para a página.
            assertFalse(play { throw IllegalStateException("app fora da Play") }.startImmediateUpdate())
        }

    @Test
    fun thePlayPageOpensInThePlayApp() {
        val market = ForceUpdateOpener.marketUri(packageName)
        resolvable(market, PLAY_STORE)

        assertTrue(play().openStorePage(market))

        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertEquals(Uri.parse(market), opened.data)
        assertEquals(PLAY_STORE, opened.`package`)
    }

    @Test
    fun theWebPageOpensWithoutForcingAnApp() {
        val web = ForceUpdateOpener.webUri(packageName)
        resolvable(web, "com.android.chrome")

        assertTrue(play().openStorePage(web))

        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(Uri.parse(web), opened.data)
        assertNull(opened.`package`)
    }

    @Test
    fun withNothingThatOpensThePageItSaysSo() {
        shadowOf(activity.application).checkActivities(true)

        assertFalse(play().openStorePage(ForceUpdateOpener.marketUri(packageName)))
        assertFalse(play().openStorePage(ForceUpdateOpener.webUri(packageName)))
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun theOpenerTriesInAppUpdatesThenThePlayAppThenTheWeb() =
        runTest {
            val fake = FakePlayUpdates()
            val opener = ForceUpdateOpener(fake, packageName)

            fake.inAppUpdates = true
            assertTrue(opener.open())
            assertEquals(emptyList<String>(), fake.openedPages)

            fake.inAppUpdates = false
            fake.pagesThatOpen += ForceUpdateOpener.marketUri(packageName)
            assertTrue(opener.open())
            assertEquals(listOf(ForceUpdateOpener.marketUri(packageName)), fake.openedPages)

            fake.openedPages.clear()
            fake.pagesThatOpen.clear()
            assertFalse(opener.open())
            assertEquals(listOf(ForceUpdateOpener.marketUri(packageName), ForceUpdateOpener.webUri(packageName)), fake.openedPages)
        }

    /** Só a Activity de [appPackage] abre [uri] (com a verificação de Activity ligada, o resto lança). */
    private fun resolvable(
        uri: String,
        appPackage: String,
    ) {
        shadowOf(activity.application).checkActivities(true)
        val parsed = Uri.parse(uri)
        val component = ComponentName(appPackage, "$appPackage.Main")
        shadowOf(activity.packageManager).apply {
            addActivityIfNotPresent(component)
            addIntentFilterForActivity(
                component,
                IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addDataScheme(parsed.scheme)
                    parsed.host?.let { addDataAuthority(it, null) }
                },
            )
        }
    }

    private companion object {
        const val VERSION_ON_PLAY = 99
        const val PLAY_STORE = "com.android.vending"
    }
}
