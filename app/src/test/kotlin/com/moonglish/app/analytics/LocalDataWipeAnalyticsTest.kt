package com.moonglish.app.analytics

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A análise de uso na limpeza da conta excluída (S-27): com o SDK iniciado, a captura para, a fila é descartada sem
 * enviar e o aparelho é esquecido (`reset()`); sem o SDK iniciado, nada é iniciado nem contatado.
 */
class LocalDataWipeAnalyticsTest {
    private class RecordingSdk : AnalyticsSdk {
        val calls = mutableListOf<String>()

        override fun start(): Boolean {
            calls += "start"
            return true
        }

        override fun optIn() {
            calls += "optIn"
        }

        override fun optOut() {
            calls += "optOut"
        }

        override fun discardQueue() {
            calls += "discardQueue"
        }

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            calls += "capture"
        }

        override fun reset() {
            calls += "reset"
        }
    }

    @Test
    fun withTheSdkStartedCaptureStopsTheQueueIsDroppedAndTheDeviceIsForgotten() {
        val sdk = RecordingSdk()
        val analytics = ConsentGatedAnalyticsController(sdk)
        analytics.setEnabled(true)

        analytics.forget()
        analytics.capture("lesson_started", emptyMap())

        assertEquals(listOf("start", "optIn", "optOut", "discardQueue", "reset"), sdk.calls)
    }

    @Test
    fun withTheAnalyticsNeverAcceptedTheSdkIsNeverStarted() {
        val sdk = RecordingSdk()
        val analytics = ConsentGatedAnalyticsController(sdk)
        analytics.setEnabled(false)

        analytics.forget()

        assertEquals(emptyList<String>(), sdk.calls)
    }
}
