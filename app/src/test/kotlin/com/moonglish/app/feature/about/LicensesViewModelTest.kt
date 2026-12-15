package com.moonglish.app.feature.about

import com.moonglish.app.data.licenses.OssLibrary
import com.moonglish.app.data.licenses.OssLicense
import com.moonglish.app.testing.MainDispatcherRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** S-26: a lista gerada no build é lida uma vez, fora da tela. */
class LicensesViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun readsTheListOnce() =
        runTest(mainDispatcher.testDispatcher) {
            var reads = 0
            val viewModel =
                LicensesViewModel {
                    reads++
                    LIBRARIES
                }
            assertNull(viewModel.libraries.value)

            testScheduler.advanceUntilIdle()

            assertEquals(LIBRARIES, viewModel.libraries.value)
            assertEquals(1, reads)
        }

    private companion object {
        val LIBRARIES = listOf(OssLibrary("A", "a:a:1", listOf(OssLicense("MIT", "MIT License"))))
    }
}
