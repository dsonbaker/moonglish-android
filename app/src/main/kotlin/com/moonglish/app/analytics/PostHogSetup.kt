package com.moonglish.app.analytics

import android.content.Context
import com.posthog.PersonProfiles
import com.posthog.PostHogInterface
import com.posthog.PostHogStateless
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig

/** Configuração do PostHog vinda do build (local.properties ou CI), nunca do código. */
data class AnalyticsSettings(
    val apiKey: String,
    val host: String,
)

/**
 * Início do PostHog conforme o ADR-0001 (hub `docs/adr/0001-telemetria.md`).
 *
 * - Sem chave configurada, o SDK não inicia.
 * - Só é iniciado com o consentimento do aluno (S-40, H11): quem chama [start] é o
 *   [ConsentGatedAnalyticsController], e só com a escolha guardada `granted`. O `optOut = true`
 *   da configuração é só uma rede de segurança: o `setup` do SDK busca a configuração remota
 *   mesmo com opt-out, por isso ele não pode rodar antes do consentimento.
 * - Nada de captura automática de ciclo de vida do app (Q4), telas, toques, deep links, gravação
 *   de sessão, pesquisas ou erros (crash é do Crashlytics), para não levar texto do aluno nem
 *   dado pessoal. Só vão os eventos da lição que o app envia de propósito.
 * - GeoIP desligado: a localização não é inferida pelo IP.
 */
object PostHogSetup {
    fun configFor(settings: AnalyticsSettings): PostHogAndroidConfig? {
        val apiKey = settings.apiKey.trim()
        if (apiKey.isEmpty()) return null
        return PostHogAndroidConfig(
            projectToken = apiKey,
            host = settings.host,
            captureApplicationLifecycleEvents = false,
            captureDeepLinks = false,
            captureScreenViews = false,
            capturePushNotificationSubscriptions = false,
            capturePushNotificationOpened = false,
        ).apply {
            optOut = true
            sessionReplay = false
            captureElementInteractions = false
            captureRageClicks = false
            captureDeadClicks = false
            surveys = false
            disableGeoIp = true
            personProfiles = PersonProfiles.IDENTIFIED_ONLY
            errorTrackingConfig.autoCapture = false
            debug = false
        }
    }

    /**
     * Inicia uma instância do SDK se houver chave e a devolve; `null` sem chave ou com falha. Uma
     * falha do SDK não derruba o app: a escolha fica guardada e a próxima abertura tenta de novo
     * (estados.md 18.5). A instância é só do app (não é o `PostHog` global), para o
     * [PostHogSdk] poder descartar a fila dela.
     */
    fun start(
        context: Context,
        settings: AnalyticsSettings,
    ): PostHogInterface? {
        val config = configFor(settings) ?: return null
        return try {
            PostHogAndroid.with(context, config)
        } catch (error: RuntimeException) {
            null
        }
    }
}

/**
 * Fila de eventos do PostHog. O SDK não tem API pública para descartar a fila sem enviá-la: `reset()`
 * não mexe nela e `close()` e `flush()` a enviam. A fila de eventos (`PostHogQueueInterface.clear()`,
 * que apaga os eventos guardados no aparelho sem rede) fica atrás de `PostHogStateless.getQueue()`,
 * protegido, então chegamos a ela por reflexão. O R8 mantém o nome desse método
 * (`proguard-rules.pro`) e o teste `postHogQueueIsDiscardedWithClearAndNeverFlushed` falha se uma
 * versão nova do SDK mudar isso.
 */
object PostHogEventQueue {
    internal const val QUEUE_GETTER = "getQueue"

    /** Descarta a fila de [instance]. Devolve `false` se a fila não foi encontrada. */
    fun discard(instance: PostHogInterface): Boolean =
        try {
            val getter = PostHogStateless::class.java.getDeclaredMethod(QUEUE_GETTER).apply { isAccessible = true }
            val queue = getter.invoke(instance) as? com.posthog.internal.PostHogQueueInterface<*>
            queue?.clear()
            queue != null
        } catch (missing: ReflectiveOperationException) {
            false
        } catch (denied: SecurityException) {
            false
        }
}

/** O PostHog atrás de [AnalyticsSdk]. Nada aqui roda antes de a escolha ser `granted`. */
class PostHogSdk(
    private val context: Context,
    private val settings: AnalyticsSettings,
) : AnalyticsSdk {
    @Volatile private var instance: PostHogInterface? = null

    override fun start(): Boolean {
        instance = PostHogSetup.start(context, settings)
        return instance != null
    }

    override fun optIn() {
        instance?.optIn()
    }

    override fun optOut() {
        instance?.optOut()
    }

    override fun discardQueue() {
        instance?.let(PostHogEventQueue::discard)
    }

    override fun reset() {
        instance?.reset()
    }

    override fun capture(
        event: String,
        properties: Map<String, Any>,
    ) {
        instance?.capture(event = event, properties = properties)
    }
}
