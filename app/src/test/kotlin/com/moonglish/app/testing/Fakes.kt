package com.moonglish.app.testing

import androidx.media3.common.Player
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentRepository
import com.moonglish.app.data.learner.LearnerSession
import com.moonglish.app.data.learner.LearnerSessionStore
import com.moonglish.app.data.learner.StoredLearner
import com.moonglish.app.data.lessons.ChoiceOption
import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.Credit
import com.moonglish.app.data.lessons.Exercise
import com.moonglish.app.data.lessons.FocusReduction
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.lessons.LessonSummary
import com.moonglish.app.data.lessons.LessonsRepository
import com.moonglish.app.data.lessons.Occurrence
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.lessons.TranscriptCue
import com.moonglish.app.data.network.AnonymousLearnerRequest
import com.moonglish.app.data.network.AnonymousLearnerSessionDto
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.AppConfigDto
import com.moonglish.app.data.network.ConnectivityMonitor
import com.moonglish.app.data.network.ContentReportDto
import com.moonglish.app.data.network.ContentReportRequestDto
import com.moonglish.app.data.network.ExerciseAttemptRequestDto
import com.moonglish.app.data.network.ExerciseAttemptResultDto
import com.moonglish.app.data.network.LearnerLevelDto
import com.moonglish.app.data.network.LessonCompletionDto
import com.moonglish.app.data.network.LessonCompletionRequestDto
import com.moonglish.app.data.network.LessonDto
import com.moonglish.app.data.network.LessonListDto
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.PlacementAnswerRequestDto
import com.moonglish.app.data.network.PlacementDto
import com.moonglish.app.data.network.PlaybackDto
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.network.SupportMessageDto
import com.moonglish.app.data.network.SupportMessageRequestDto
import com.moonglish.app.data.network.WelcomeSampleDto
import com.moonglish.app.data.reports.ContentReport
import com.moonglish.app.data.reports.ContentReportSender
import com.moonglish.app.feature.lesson.LessonFeedViewModel
import com.moonglish.app.media.ClipPlayer
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.media.ClipReadiness
import com.moonglish.app.media.ExplanationPlayer
import com.moonglish.app.media.PreloadRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.time.Instant

/** Resposta HTTP de erro como o Retrofit lança. */
fun httpError(status: Int): HttpException = HttpException(Response.error<Any>(status, "".toResponseBody()))

/** API falsa: registra as chamadas e responde o que o teste mandar. */
class FakeMoonglishApi : MoonglishApi {
    val anonymousRequests = mutableListOf<AnonymousLearnerRequest>()
    val authorizations = mutableListOf<String>()

    var learnerId = "0197c9e0-7a00-7000-8000-000000000001"
    var expiresAt = "2026-12-28T12:00:00Z"
    var anonymousError: Exception? = null

    /** Respostas de `listLessons`, uma por chamada; a última se repete. */
    val lessonResponses = mutableListOf<() -> LessonListDto>({ LessonListDto(emptyList()) })

    /** `installation_id` que o servidor já conhece: a primeira chamada de cada um responde 201, as outras 200. */
    private val knownInstallations = mutableSetOf<String>()

    /** O servidor já conhece [installationId] (aluno de antes): a renovação dele responde 200. */
    fun knowInstallation(installationId: String) {
        knownInstallations += installationId
    }

    /** Resposta de `getAppConfig`; sem valor, a chamada falha como 500. */
    var appConfigResponse: () -> AppConfigDto = { throw httpError(500) }
    var appConfigCalls = 0

    override suspend fun getAppConfig(): AppConfigDto {
        appConfigCalls++
        return appConfigResponse()
    }

    /** Resposta de `getWelcomeSample` (S-02); sem valor, 404: o servidor não tem amostra. */
    var welcomeSampleResponse: suspend () -> WelcomeSampleDto = { throw httpError(404) }
    var welcomeSampleCalls = 0

    override suspend fun getWelcomeSample(authorization: String): WelcomeSampleDto {
        authorizations += authorization
        welcomeSampleCalls++
        return welcomeSampleResponse()
    }

    /** Cada `deleteCurrentLearner`: o `Authorization` e o `Analytics-Distinct-Id` (nulo sem o cabeçalho). */
    val deleteRequests = mutableListOf<Pair<String, String?>>()

    /** Status de `deleteCurrentLearner`, um por chamada; o último se repete. */
    val deleteStatuses = mutableListOf(204)

    /** Cada `createSupportMessage`, com o corpo do pedido. */
    val supportRequests = mutableListOf<SupportMessageRequestDto>()

    override suspend fun createSupportMessage(
        authorization: String,
        request: SupportMessageRequestDto,
    ): Response<SupportMessageDto> {
        supportRequests += request
        return Response.success(201, SupportMessageDto(id = "0197c9e0-7a00-7000-8000-0000000000c1"))
    }

    override suspend fun deleteCurrentLearner(
        authorization: String,
        analyticsDistinctId: String?,
    ): Response<Unit> {
        deleteRequests += authorization to analyticsDistinctId
        val status = if (deleteStatuses.size > 1) deleteStatuses.removeAt(0) else deleteStatuses.single()
        return if (status in 200..299) Response.success(status, Unit) else Response.error(status, "".toResponseBody())
    }

    override suspend fun createAnonymousLearner(request: AnonymousLearnerRequest): Response<AnonymousLearnerSessionDto> {
        anonymousRequests += request
        anonymousError?.let { throw it }
        val status = if (knownInstallations.add(request.installationId)) 201 else 200
        return Response.success(
            status,
            AnonymousLearnerSessionDto(
                learnerId = learnerId,
                accessToken = "token-${anonymousRequests.size}",
                tokenType = "Bearer",
                expiresAt = expiresAt,
            ),
        )
    }

    override suspend fun listLessons(authorization: String): LessonListDto {
        authorizations += authorization
        val index = (authorizations.size - 1).coerceAtMost(lessonResponses.lastIndex)
        return lessonResponses[index]()
    }

    /** Resposta de `getLesson`; sem valor, a chamada falha como 404. */
    var lessonResponse: (String) -> LessonDto = { throw httpError(404) }
    val lessonRequests = mutableListOf<String>()

    override suspend fun getLesson(
        authorization: String,
        id: String,
    ): LessonDto {
        authorizations += authorization
        lessonRequests += id
        return lessonResponse(id)
    }

    /** Resposta de `renewClipPlayback`; sem valor, a chamada falha como 404. */
    var playbackResponse: (String) -> PlaybackDto = { throw httpError(404) }
    val playbackRequests = mutableListOf<String>()

    override suspend fun renewClipPlayback(
        authorization: String,
        id: String,
    ): PlaybackDto {
        authorizations += authorization
        playbackRequests += id
        return playbackResponse(id)
    }

    /** Uma chamada a `createExerciseAttempt`: lição, `Idempotency-Key` e corpo. */
    data class AttemptCall(
        val lessonId: String,
        val idempotencyKey: String,
        val request: ExerciseAttemptRequestDto,
    )

    val attemptCalls = mutableListOf<AttemptCall>()

    /** Resposta de `createExerciseAttempt`; sem valor, a chamada falha como 404. */
    var attemptResponse: (AttemptCall) -> ExerciseAttemptResultDto = { throw httpError(404) }

    override suspend fun createExerciseAttempt(
        authorization: String,
        lessonId: String,
        idempotencyKey: String,
        request: ExerciseAttemptRequestDto,
    ): ExerciseAttemptResultDto {
        authorizations += authorization
        val call = AttemptCall(lessonId, idempotencyKey, request)
        attemptCalls += call
        return attemptResponse(call)
    }

    /** Uma chamada a `createLessonCompletion`: lição, `Idempotency-Key` e corpo. */
    data class CompletionCall(
        val lessonId: String,
        val idempotencyKey: String,
        val request: LessonCompletionRequestDto,
    )

    val completionCalls = mutableListOf<CompletionCall>()

    /** Resposta de `createLessonCompletion`; sem valor, a chamada falha como 404. */
    var completionResponse: (CompletionCall) -> LessonCompletionDto = { throw httpError(404) }

    override suspend fun createLessonCompletion(
        authorization: String,
        lessonId: String,
        idempotencyKey: String,
        request: LessonCompletionRequestDto,
    ): LessonCompletionDto {
        authorizations += authorization
        val call = CompletionCall(lessonId, idempotencyKey, request)
        completionCalls += call
        return completionResponse(call)
    }

    /** Uma chamada a `createContentReport`: `Idempotency-Key` e corpo. */
    data class ReportCall(
        val idempotencyKey: String,
        val request: ContentReportRequestDto,
    )

    val reportCalls = mutableListOf<ReportCall>()

    /** Resposta de `createContentReport`; sem valor, a chamada falha como 404. */
    var reportResponse: (ReportCall) -> ContentReportDto = { throw httpError(404) }

    override suspend fun createContentReport(
        authorization: String,
        idempotencyKey: String,
        request: ContentReportRequestDto,
    ): ContentReportDto {
        authorizations += authorization
        val call = ReportCall(idempotencyKey, request)
        reportCalls += call
        return reportResponse(call)
    }

    /** Resposta de `getProgress`; sem valor, a chamada falha como 404. */
    var progressResponse: () -> ProgressDto = { throw httpError(404) }
    var progressCalls = 0

    override suspend fun getProgress(authorization: String): ProgressDto {
        authorizations += authorization
        progressCalls++
        return progressResponse()
    }

    val settingsCalls = mutableListOf<ProgressSettingsRequestDto>()

    /** Resposta de `updateProgressSettings`; sem valor, a chamada falha como 404. */
    var settingsResponse: (ProgressSettingsRequestDto) -> ProgressDto = { throw httpError(404) }

    override suspend fun updateProgressSettings(
        authorization: String,
        request: ProgressSettingsRequestDto,
    ): ProgressDto {
        authorizations += authorization
        settingsCalls += request
        return settingsResponse(request)
    }

    /** Resposta de "Sou iniciante"; sem valor, grava A1. */
    var beginnerResponse: () -> LearnerLevelDto = { LearnerLevelDto("A1") }
    var beginnerCalls = 0

    override suspend fun choosePlacementBeginner(authorization: String): LearnerLevelDto {
        authorizations += authorization
        beginnerCalls++
        return beginnerResponse()
    }

    /** Resposta de `createPlacement`; sem valor, a chamada falha como 404 (o teste da S-03 não começa). */
    var placementResponse: () -> PlacementDto = { throw httpError(404) }
    var placementCalls = 0

    override suspend fun createPlacement(authorization: String): PlacementDto {
        authorizations += authorization
        placementCalls++
        return placementResponse()
    }

    /** Uma chamada a `createPlacementAnswer`: o teste e o corpo (item e alternativa). */
    data class PlacementAnswerCall(
        val placementId: String,
        val request: PlacementAnswerRequestDto,
    )

    val placementAnswerCalls = mutableListOf<PlacementAnswerCall>()

    /** Resposta de `createPlacementAnswer`; sem valor, a chamada falha como 404. */
    var placementAnswerResponse: (PlacementAnswerCall) -> PlacementDto = { throw httpError(404) }

    override suspend fun createPlacementAnswer(
        authorization: String,
        placementId: String,
        request: PlacementAnswerRequestDto,
    ): PlacementDto {
        authorizations += authorization
        val call = PlacementAnswerCall(placementId, request)
        placementAnswerCalls += call
        return placementAnswerResponse(call)
    }
}

/**
 * Envio falso do Reporte: registra cada envio com a chave e responde o que o teste mandar. Com [gate],
 * a resposta espera o teste completar o `CompletableDeferred` (para ver o estado "Enviando").
 */
class FakeContentReportSender : ContentReportSender {
    data class Sent(
        val report: ContentReport,
        val idempotencyKey: String,
    )

    val sent = mutableListOf<Sent>()
    var result: ApiResult<Unit> = ApiResult.Success(Unit)
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun send(
        report: ContentReport,
        idempotencyKey: String,
    ): ApiResult<Unit> {
        sent += Sent(report, idempotencyKey)
        gate?.await()
        return result
    }
}

/** Armazenamento em memória que sobrevive entre instâncias do repositório (como "reabrir o app"). */
class InMemoryLearnerSessionStore(
    var stored: StoredLearner = StoredLearner(installationId = null, session = null),
) : LearnerSessionStore {
    override suspend fun read(): StoredLearner = stored

    override suspend fun saveInstallationId(installationId: String) {
        stored = stored.copy(installationId = installationId)
    }

    override suspend fun saveSession(session: LearnerSession) {
        stored = stored.copy(session = session)
    }
}

class FakeConnectivityMonitor(
    online: Boolean = true,
) : ConnectivityMonitor {
    private val state = MutableStateFlow(online)

    override fun isOnline(): Boolean = state.value

    override val online: Flow<Boolean> = state

    fun setOnline(online: Boolean) {
        state.value = online
    }
}

/** Repositório de lições falso; com [gate], a chamada espera o teste liberar. */
class FakeLessonsRepository(
    var result: ApiResult<List<LessonSummary>> = ApiResult.Success(emptyList()),
) : LessonsRepository {
    var calls = 0
    var gate: CompletableDeferred<Unit>? = null

    /** Detalhe por lição; sem valor, devolve [lessonDetail] com o id pedido. */
    val details = mutableMapOf<String, ApiResult<LessonDetail>>()
    val detailRequests = mutableListOf<String>()

    /** Respostas de renovação, uma por chamada; a última se repete. */
    val renewals = mutableListOf<ApiResult<Playback>>()
    val renewRequests = mutableListOf<String>()

    override suspend fun lessons(): ApiResult<List<LessonSummary>> {
        calls++
        gate?.await()
        return result
    }

    override suspend fun lesson(id: String): ApiResult<LessonDetail> {
        detailRequests += id
        return details[id] ?: ApiResult.Success(lessonDetail(id))
    }

    /** Quanto cada renovação demora (tempo virtual), para ver o Carregando de cada ocorrência. */
    var renewDelayMillis = 0L

    override suspend fun renewPlayback(clipId: String): ApiResult<Playback> {
        renewRequests += clipId
        if (renewDelayMillis > 0) delay(renewDelayMillis)
        val index = (renewRequests.size - 1).coerceAtMost(renewals.lastIndex)
        return if (index < 0) ApiResult.Failure(ApiError.Network) else renewals[index]
    }
}

/** Agora dos testes da lição: a URL assinada do exemplo vale até [PLAYBACK_EXPIRES_AT]. */
val TEST_NOW: Instant = Instant.parse("2026-11-29T12:00:00Z")
val PLAYBACK_EXPIRES_AT: Instant = Instant.parse("2026-11-29T13:00:00Z")

/** Os 2 exercícios do exemplo `licao-gonna` do contrato: a escolha e depois a lacuna (D2). */
val CHOICE_EXERCISE =
    Exercise.MeaningChoice(
        id = "0197c9e0-4a00-7000-8000-000000000031",
        position = 1,
        prompt = "O que ele quis dizer?",
        options =
            listOf(
                ChoiceOption("0197c9e0-5a00-7000-8000-000000000311", "Ele quer um café."),
                ChoiceOption("0197c9e0-5a00-7000-8000-000000000312", "Ele vai pegar um café."),
                ChoiceOption("0197c9e0-5a00-7000-8000-000000000313", "Ele pegou um café."),
                ChoiceOption("0197c9e0-5a00-7000-8000-000000000314", "Ele vai fazer um café."),
            ),
        correctOptionId = "0197c9e0-5a00-7000-8000-000000000312",
    )

val GAP_EXERCISE =
    Exercise.ListenGap(
        id = "0197c9e0-4a00-7000-8000-000000000032",
        position = 2,
        prompt = "Complete com o que você ouviu",
        textBefore = "I'm ",
        textAfter = " grab some coffee.",
        expectedAnswer = "gonna",
        acceptedAnswers = listOf("gonna", "going to"),
    )

/** Detalhe da lição como o exemplo `licao-gonna` do contrato: trecho de 6 s com legendas e 2 exercícios. */
fun lessonDetail(
    id: String = "0197c9e0-1a00-7000-8000-000000000003",
    clipId: String = "clip-$id",
    expiresAt: Instant = PLAYBACK_EXPIRES_AT,
    exercises: List<Exercise> = listOf(CHOICE_EXERCISE, GAP_EXERCISE),
): LessonDetail =
    LessonDetail(
        id = id,
        title = "Vou pegar um café",
        cefrLevel = "A2",
        nextLessonId = null,
        exercises = exercises,
        clip =
            Clip(
                id = clipId,
                durationMs = 6_000,
                credit = Credit("Curta de exemplo 3", "cena 1, 0:42", "Curta fictício para testes, licença CC BY 4.0"),
                playback = Playback(clipId, "https://stream.example/$clipId/token-1/video.m3u8", expiresAt),
                englishCues =
                    listOf(
                        TranscriptCue(0, 900, "Hold on."),
                        TranscriptCue(1_100, 3_400, "I'm gonna grab some coffee."),
                        TranscriptCue(3_700, 5_600, "Want one?"),
                    ),
                portugueseCues =
                    listOf(
                        TranscriptCue(0, 900, "Espera aí."),
                        TranscriptCue(1_100, 3_400, "Vou pegar um café."),
                        TranscriptCue(3_700, 5_600, "Quer um?"),
                    ),
            ),
    )

class FakeConsentRepository(
    initial: ConsentPreferences = ConsentPreferences(),
) : ConsentRepository {
    private val state = MutableStateFlow(initial)
    var failWrites = false

    val current: ConsentPreferences get() = state.value

    override val preferences: Flow<ConsentPreferences> = state

    override suspend fun setConsent(consent: AnalyticsConsent) {
        if (failWrites) throw IOException("disco cheio")
        state.value = state.value.copy(consent = consent)
    }

    override suspend fun recordDismissal() {
        if (failWrites) throw IOException("disco cheio")
        state.value = state.value.copy(dismissals = (state.value.dismissals + 1).coerceAtMost(2))
    }
}

/** As 4 lições do exemplo `lista-com-proxima` do contrato: 2 concluídas, a 3ª é a próxima. */
fun contractLessons(statuses: List<LessonStatus> = CONTRACT_STATUSES): List<LessonSummary> =
    CONTRACT_WORKS.mapIndexed { index, (work, level, form) ->
        LessonSummary(
            id = "0197c9e0-1a00-7000-8000-00000000000${index + 1}",
            position = index + 1,
            title = "Lição ${index + 1}",
            workTitle = work,
            cefrLevel = level,
            focusReduction = FocusReduction(id = "r${index + 1}", form = form, fullForm = "forma completa"),
            status = statuses[index],
        )
    }

private val CONTRACT_STATUSES =
    listOf(LessonStatus.COMPLETED, LessonStatus.COMPLETED, LessonStatus.NEXT, LessonStatus.AVAILABLE)

private val CONTRACT_WORKS =
    listOf(
        Triple("Curta de exemplo 1", "A2", "wanna"),
        Triple("Curta de exemplo 2", "A2", "gotta"),
        Triple("Curta de exemplo 3", "A2", "gonna"),
        Triple("Curta de exemplo 4", "B1", "lemme"),
    )

/** Registra os eventos de análise na ordem, com as propriedades. */
class RecordingAnalyticsEvents : AnalyticsEvents {
    val events = mutableListOf<Pair<String, Map<String, Any>>>()

    val names: List<String> get() = events.map { it.first }

    fun last(name: String): Map<String, Any> = events.last { it.first == name }.second

    override fun capture(
        event: String,
        properties: Map<String, Any>,
    ) {
        events += event to properties
    }
}

/** Player falso: registra os comandos e deixa o teste emitir os eventos do player. */
class FakeClipPlayer : ClipPlayer {
    private val flow = MutableSharedFlow<ClipPlayerEvent>(extraBufferCapacity = 64)
    override val events: Flow<ClipPlayerEvent> = flow
    override val pagePlayers: StateFlow<Map<Int, Player>> = MutableStateFlow(emptyMap())

    /** Páginas que já mostram o primeiro quadro do trecho (P31c); o teste muda à mão. */
    override val firstFramePages = MutableStateFlow<Set<Int>>(emptySet())

    val commands = mutableListOf<String>()
    val loads = mutableListOf<Triple<String, String, Long>>()
    var preloads: List<PreloadRequest> = emptyList()

    /** Página da tela no último [preload]. */
    var preloadIndex: Int? = null

    /** Ordem das chamadas de pré-carga e de carga: `preload:<página>` e `load:<trecho>`. */
    val calls = mutableListOf<String>()

    /** Como cada trecho está na página da tela (P30b); sem valor, não carregado. */
    val readiness = mutableMapOf<String, ClipReadiness>()
    var playing = false
    var slowOn = false
    var released = false

    override var positionMs: Long = 0
    override var durationMs: Long? = null

    /**
     * Parado por [stop] e ainda sem [load]: como o Media3 ([com.moonglish.app.media.Media3ClipPlayer.stop] esquece o
     * trecho), o player não conta mais nada, e o que o teste emitir nesse meio tempo se perde.
     */
    var stopped = false
        private set

    fun emit(event: ClipPlayerEvent) {
        if (stopped) return
        check(flow.tryEmit(event))
    }

    override fun readiness(
        clipId: String,
        url: String,
    ): ClipReadiness = readiness[clipId] ?: ClipReadiness.NOT_LOADED

    override fun load(
        clipId: String,
        url: String,
        startPositionMs: Long,
    ) {
        loads += Triple(clipId, url, startPositionMs)
        calls += "load:$clipId"
        positionMs = startPositionMs
        stopped = false
        // Como o Media3: carregar tira o pedaço do player.
        loop = null
        commands += "load"
    }

    override fun play() {
        playing = true
        commands += "play"
    }

    override fun pause() {
        playing = false
        commands += "pause"
    }

    override fun seekTo(positionMs: Long) {
        this.positionMs = positionMs
        commands += "seek:$positionMs"
        endIfAtClipEnd()
    }

    override fun scrubTo(positionMs: Long) {
        this.positionMs = positionMs
        commands += "scrub:$positionMs"
        endIfAtClipEnd()
    }

    /**
     * Fim do trecho, para simular o Media3 que vai a STATE_ENDED ao buscar o fim exato, mesmo pausado:
     * com valor, buscar [clipEndMs] ou depois emite [ClipPlayerEvent.Ended]. Nulo (padrão), buscar
     * não emite nada, como antes.
     */
    var clipEndMs: Long? = null

    private fun endIfAtClipEnd() {
        val end = clipEndMs ?: return
        val clipId = loads.lastOrNull()?.first ?: return
        if (positionMs >= end) emit(ClipPlayerEvent.Ended(clipId))
    }

    /** Pedaço escolhido no player (P36c), como `início..fim`; nulo sem pedaço. */
    var loop: LongRange? = null

    override fun setLoop(
        startMs: Long,
        endMs: Long,
    ) {
        loop = startMs..endMs
        commands += "loop:$startMs-$endMs"
    }

    override fun clearLoop() {
        loop = null
        commands += "loop:off"
    }

    override fun setSlow(slow: Boolean) {
        slowOn = slow
        commands += "slow:$slow"
    }

    override fun stop() {
        playing = false
        loop = null
        stopped = true
        commands += "stop"
    }

    override fun preload(
        requests: List<PreloadRequest>,
        currentIndex: Int,
    ) {
        preloads = requests
        preloadIndex = currentIndex
        calls += "preload:$currentIndex"
    }

    override fun release() {
        released = true
    }
}

/** A lição do feed com player, repositório e eventos falsos (sem Media3 nem rede nos testes de tela). */
fun fakeLessonFeedViewModel(
    repository: FakeLessonsRepository = FakeLessonsRepository(),
    player: FakeClipPlayer = FakeClipPlayer(),
    events: RecordingAnalyticsEvents = RecordingAnalyticsEvents(),
): LessonFeedViewModel =
    LessonFeedViewModel(
        repository = repository,
        player = player,
        events = events,
        connectivity = FakeConnectivityMonitor(),
        now = { TEST_NOW },
    )

/** A redução `gonna` do exemplo `licao-gonna` do contrato, com o que a S-10 mostra. */
val GONNA_REDUCTION =
    FocusReduction(
        id = "0197c9e0-3a00-7000-8000-000000000003",
        form = "gonna",
        fullForm = "going to",
        phrase = "I'm gonna grab some coffee.",
        meaning = "Vou pegar um café.",
        explanation = "Na fala rápida, going to vira gonna. O go e o to se emendam e o t quase some.",
        highlight = 4 until 9,
    )

/** As 3 ocorrências de `gonna` (o exemplo do contrato traz 2; a terceira segue o mesmo formato). */
fun gonnaOccurrences(expiresAt: Instant = PLAYBACK_EXPIRES_AT): List<Occurrence> =
    listOf(
        Triple("Curta de exemplo 5", "cena 2, 1:10", "We're gonna be late."),
        Triple("Curta de exemplo 6", "cena 4, 0:15", "Are you gonna eat that?"),
        Triple("Curta de exemplo 7", "cena 1, 0:05", "It's gonna rain."),
    ).mapIndexed { index, (work, origin, line) ->
        val clipId = "0197c9e0-2a00-7000-8000-00000000003${index + 1}"
        Occurrence(
            id = "0197c9e0-6a00-7000-8000-00000000003${index + 1}",
            position = index + 1,
            clip =
                Clip(
                    id = clipId,
                    durationMs = 3_000,
                    credit = Credit(work, origin, "Curta fictício para testes, licença CC BY 4.0"),
                    playback = Playback(clipId, "https://stream.example/$clipId/token-1/video.m3u8", expiresAt),
                    englishCues = listOf(TranscriptCue(300, 2_500, line)),
                    portugueseCues = emptyList(),
                ),
        )
    }

/** O detalhe da lição com a redução completa e as 3 ocorrências da S-10 (ticket 06). */
fun explanationDetail(
    occurrences: List<Occurrence> = gonnaOccurrences(),
    reduction: FocusReduction = GONNA_REDUCTION,
): LessonDetail = lessonDetail().copy(focusReduction = reduction, occurrences = occurrences)

/** Player falso da S-10: registra as cargas e os comandos e deixa o teste emitir os eventos. */
class FakeExplanationPlayer : ExplanationPlayer {
    private val flow = MutableSharedFlow<ClipPlayerEvent>(extraBufferCapacity = 64)
    override val events: Flow<ClipPlayerEvent> = flow
    override val surfacePlayer: StateFlow<Player?> = MutableStateFlow(null)
    override var positionMs: Long = 0

    /** Cargas: trecho, URL e velocidade. */
    val loads = mutableListOf<Triple<String, String, Float>>()
    val commands = mutableListOf<String>()
    var playing = false

    /** O trecho carregado agora; nulo depois de [stop]. */
    val loadedClipId: String? get() = if (stopped) null else loads.lastOrNull()?.first
    private var stopped = true

    fun emit(event: ClipPlayerEvent) {
        check(flow.tryEmit(event))
    }

    /** O sistema pausa o player sem o app pedir (foco de áudio perdido, fone desconectado). */
    fun pauseBySystem() {
        playing = false
        emit(ClipPlayerEvent.PausedBySystem(checkNotNull(loadedClipId)))
    }

    override fun load(
        clipId: String,
        url: String,
        speed: Float,
    ) {
        loads += Triple(clipId, url, speed)
        stopped = false
        positionMs = 0
        commands += "load:$clipId"
    }

    override fun play() {
        playing = true
        commands += "play"
    }

    override fun pause() {
        playing = false
        commands += "pause"
    }

    override fun seekTo(positionMs: Long) {
        this.positionMs = positionMs
        commands += "seek:$positionMs"
    }

    override fun stop() {
        playing = false
        stopped = true
        commands += "stop"
    }

    override fun release() = Unit
}
