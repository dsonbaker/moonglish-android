package com.moonglish.app.testing

import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.learner.LearnerSession
import com.moonglish.app.data.learner.StoredLearner
import com.moonglish.app.data.network.DayProgressDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.onboarding.AboutYouAnswers
import com.moonglish.app.data.onboarding.AboutYouRepository
import com.moonglish.app.data.onboarding.AboutYouStore
import com.moonglish.app.data.onboarding.NetworkAboutYouRemote
import com.moonglish.app.data.onboarding.NetworkOnboardingRemote
import com.moonglish.app.data.onboarding.NetworkWelcomeSampleRemote
import com.moonglish.app.data.onboarding.OnboardingRepository
import com.moonglish.app.data.onboarding.OnboardingStore
import com.moonglish.app.data.onboarding.StoredAboutYou
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.data.onboarding.WelcomeSample
import com.moonglish.app.data.onboarding.WelcomeSampleRepository
import com.moonglish.app.data.onboarding.WelcomeSampleStore
import com.moonglish.app.data.placement.PlacementRepository
import com.moonglish.app.feature.onboarding.OnboardingViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** O que o aparelho guarda da primeira abertura, em memória e sobrevivendo entre "processos" do teste. */
class InMemoryOnboardingStore(
    /** `null`: o aparelho nunca guardou estado de primeira abertura (instalação nova ou versão anterior). */
    var stored: StoredOnboarding? = null,
) : OnboardingStore {
    override suspend fun read(): StoredOnboarding? = stored

    override suspend fun write(onboarding: StoredOnboarding) {
        stored = onboarding
    }
}

/** As respostas da S-44 guardadas no aparelho, em memória. `null`: a S-44 ainda não terminou. */
class InMemoryAboutYouStore(
    var stored: StoredAboutYou? = null,
) : AboutYouStore {
    override suspend fun read(): StoredAboutYou? = stored

    override suspend fun write(aboutYou: StoredAboutYou) {
        stored = aboutYou
    }

    companion object {
        /** A S-44 já passou neste aparelho, pulada: os testes que não são dela vão da S-40 direto ao teste. */
        fun skipped(): InMemoryAboutYouStore = InMemoryAboutYouStore(StoredAboutYou(AboutYouAnswers(), pending = false))
    }
}

/** A última amostra da S-02 guardada no aparelho, em memória. */
class InMemoryWelcomeSampleStore(
    var stored: WelcomeSample? = null,
) : WelcomeSampleStore {
    override suspend fun read(): WelcomeSample? = stored

    override suspend fun write(sample: WelcomeSample?) {
        stored = sample
    }
}

/** Erro HTTP com o corpo `application/problem+json` do contrato (e o `cefr_level` do 409 `learner_has_level`). */
fun problemError(
    status: Int,
    code: String,
    cefrLevel: String? = null,
): HttpException {
    val level = cefrLevel?.let { ""","cefr_level":"$it"""" } ?: ""
    val body = """{"type":"about:blank","title":"Conflict","status":$status,"code":"$code"$level}"""
    return HttpException(Response.error<Any>(status, body.toResponseBody("application/problem+json".toMediaType())))
}

/** `Progress` do contrato com o nível e a primeira abertura (L7); `null` em [completed] é o servidor antigo. */
fun progressDto(
    cefrLevel: String?,
    completed: Boolean?,
    dailyGoal: Int = 3,
): ProgressDto =
    ProgressDto(
        dailyGoal = dailyGoal,
        timezone = "America/Sao_Paulo",
        today = DayProgressDto(date = "2026-11-29", lessonsCompleted = 0, goalMet = false),
        cefrLevel = cefrLevel,
        onboardingCompleted = completed,
    )

/** O fuso do celular nos testes da primeira abertura. */
val ONBOARDING_ZONE: ZoneId = ZoneId.of("America/Sao_Paulo")

/** Sessão de um aluno que já existia antes do teste de nível, válida no [TEST_NOW]. */
val OLD_LEARNER: StoredLearner =
    StoredLearner(
        installationId = "6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a6b",
        session = LearnerSession("0197c9e0-7a00-7000-8000-000000000001", "token-antigo", Instant.parse("2026-12-28T12:00:00Z")),
    )

/**
 * A primeira abertura montada como no app, com a API falsa no lugar da rede: aluno anônimo de verdade
 * ([LearnerRepository]), as chamadas reais ([NetworkOnboardingRemote], [PlacementRepository]) e o
 * [OnboardingRepository]. O trecho da S-03 toca no [player] falso, no lugar do Media3; [now] é o relógio da
 * reprodução assinada. Cada [viewModel] é um processo novo (aluno, gate da S-40 e ViewModel), com o mesmo
 * aparelho ([sessions], [store], [consent]).
 */
class OnboardingRig(
    val api: FakeMoonglishApi = FakeMoonglishApi(),
    val sessions: InMemoryLearnerSessionStore = InMemoryLearnerSessionStore(),
    val store: InMemoryOnboardingStore = InMemoryOnboardingStore(),
    val connectivity: FakeConnectivityMonitor = FakeConnectivityMonitor(),
    val consent: FakeConsentRepository = FakeConsentRepository(),
    val events: AnalyticsEvents = RecordingAnalyticsEvents(),
    val player: FakeClipPlayer = FakeClipPlayer(),
    /** A S-44 já passou (pulada) por padrão; os testes dela começam com o aparelho sem resposta. */
    val aboutYouStore: InMemoryAboutYouStore = InMemoryAboutYouStore.skipped(),
    val sampleStore: InMemoryWelcomeSampleStore = InMemoryWelcomeSampleStore(),
    val samplePlayer: FakeExplanationPlayer = FakeExplanationPlayer(),
    /**
     * Onde a gravação e o envio da S-44 rodam (o escopo do processo no app). Com `runTest`, passe o `backgroundScope`;
     * sem ele, o escopo é do próprio rig, e o teste que passa pela S-44 o cancela no fim com [close].
     */
    val aboutYouScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
) {
    /** Cancela o [aboutYouScope]: nenhum envio da S-44 passa para o teste seguinte. */
    fun close() {
        aboutYouScope.cancel()
    }

    /** Agora, para a reprodução assinada do trecho da S-03 (vence em [PLAYBACK_EXPIRES_AT]). */
    var now: Instant = TEST_NOW

    /** O progresso que a meta diária recebeu da S-04. */
    val savedProgress = mutableListOf<ProgressDto>()

    lateinit var learner: LearnerRepository
        private set

    lateinit var gate: ConsentPromptGate
        private set

    lateinit var repository: OnboardingRepository
        private set

    lateinit var aboutYou: AboutYouRepository
        private set

    lateinit var welcomeSample: WelcomeSampleRepository
        private set

    /** O corpo de cada `PATCH /v1/progress/settings`, como sai no fio. */
    val settingsJson: List<String>
        get() = api.settingsCalls.map { NetworkModule.json.encodeToString(ProgressSettingsRequestDto.serializer(), it) }

    /** O aluno anônimo de um processo novo, sobre o mesmo aparelho ([sessions]) e a mesma [api]. */
    fun newLearner(): LearnerRepository =
        LearnerRepository(
            api = api,
            store = sessions,
            clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC),
            newInstallationId = { "0d6c5b4a-3f2e-4d1c-8b7a-6f5e4d3c2b1a" },
        )

    /** Um processo novo. Com [learner], a abertura usa o aluno que outra parte do app (a meta diária) já usou. */
    fun viewModel(learner: LearnerRepository = newLearner()): OnboardingViewModel {
        this.learner = learner
        gate = ConsentPromptGate(consent)
        repository =
            OnboardingRepository(
                remote = NetworkOnboardingRemote(api = api, learner = learner, json = NetworkModule.json),
                store = store,
                isOnline = connectivity::isOnline,
                onProgressSaved = { savedProgress += it },
                zone = { ONBOARDING_ZONE },
            )
        aboutYou =
            AboutYouRepository(
                remote = NetworkAboutYouRemote(api = api, learner = learner, json = NetworkModule.json),
                store = aboutYouStore,
                isOnline = connectivity::isOnline,
                scope = aboutYouScope,
            )
        welcomeSample =
            WelcomeSampleRepository(
                remote = NetworkWelcomeSampleRemote(api = api, learner = learner, json = NetworkModule.json),
                store = sampleStore,
                isOnline = connectivity::isOnline,
            )
        return reopen()
    }

    /**
     * O app reaberto pelo ícone com o processo vivo: um ViewModel novo com o mesmo aluno, o mesmo gate da S-40
     * e o mesmo [repository] do último [viewModel].
     */
    fun reopen(): OnboardingViewModel =
        OnboardingViewModel(
            repository = repository,
            connectivity = connectivity,
            consent = consent,
            promptGate = gate,
            events = events,
            placement = PlacementRepository(api = api, learner = learner, json = NetworkModule.json, isOnline = connectivity::isOnline),
            playerFactory = { player },
            aboutYou = aboutYou,
            welcomeSampleRepository = welcomeSample,
            samplePlayerFactory = { samplePlayer },
            now = { now },
        )
}
