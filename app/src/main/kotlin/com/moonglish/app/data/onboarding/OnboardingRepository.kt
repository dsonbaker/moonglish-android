package com.moonglish.app.data.onboarding

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.network.apiCall
import com.moonglish.app.data.network.map
import com.moonglish.app.data.progress.DailyGoalRules
import kotlinx.serialization.json.Json
import java.time.ZoneId

/** As chamadas da primeira abertura, já convertidas em [ApiResult]. */
interface OnboardingRemote {
    /** Garante o aluno anônimo; `true` quando ele nasceu (201) neste processo, ainda sem nível. */
    suspend fun learnerIsNew(): ApiResult<Boolean>

    /** `GET /v1/progress`: o nível e a primeira abertura concluída (L7). */
    suspend fun progress(): ApiResult<ProgressDto>

    /** `POST /v1/placement/beginner`: o nível gravado (A1). */
    suspend fun chooseBeginner(): ApiResult<String>

    /** `PATCH /v1/progress/settings` com a meta da S-04 e `onboarding_completed: true`. */
    suspend fun completeOnboarding(request: ProgressSettingsRequestDto): ApiResult<ProgressDto>

    /** Sem rede: o aparelho tem token do aluno anônimo guardado antes deste processo. */
    suspend fun learnerSavedBeforeThisProcess(): Boolean
}

/** As chamadas reais, com o token do aluno anônimo (renovado uma vez num 401, como as outras). */
class NetworkOnboardingRemote(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
) : OnboardingRemote {
    override suspend fun learnerIsNew(): ApiResult<Boolean> =
        apiCall(json) {
            learner.accessToken()
            learner.createdInThisProcess
        }

    override suspend fun progress(): ApiResult<ProgressDto> =
        apiCall(json) { learner.withAuthorization { authorization -> api.getProgress(authorization) } }

    override suspend fun chooseBeginner(): ApiResult<String> =
        apiCall(json) { learner.withAuthorization { authorization -> api.choosePlacementBeginner(authorization) } }
            .map { it.cefrLevel }

    override suspend fun completeOnboarding(request: ProgressSettingsRequestDto): ApiResult<ProgressDto> =
        apiCall(json) { learner.withAuthorization { authorization -> api.updateProgressSettings(authorization, request) } }

    override suspend fun learnerSavedBeforeThisProcess(): Boolean = learner.hasSessionFromBeforeThisProcess()
}

/** A rota da abertura, ou por que ela não saiu. */
sealed interface RouteResolution {
    data class Resolved(
        val route: OpeningRoute,
    ) : RouteResolution

    /**
     * O servidor não respondeu: [offline] sem rede. [lastKnownLevel] é o nível guardado da última resposta,
     * com a primeira abertura por concluir: a abertura mostra a S-04 com ele (L2).
     */
    data class Unresolved(
        val offline: Boolean,
        val lastKnownLevel: PlacementLevel?,
    ) : RouteResolution
}

/** Resultado do "Sou iniciante" (H3). */
sealed interface BeginnerOutcome {
    /**
     * O aluno tem [level] gravado e a primeira abertura por concluir: a S-04 abre com ele. Com A1, o servidor
     * confirmou o "Sou iniciante" (200, ou o 409 com A1 de um pedido anterior que chegou).
     */
    data class Saved(
        val level: PlacementLevel,
    ) : BeginnerOutcome

    /** 409 `learner_has_level` de um aluno que já concluiu a primeira abertura: Hoje (L7). */
    data object AlreadyCompleted : BeginnerOutcome

    data class Failed(
        val offline: Boolean,
    ) : BeginnerOutcome
}

/** Resultado da meta da S-04 com a primeira abertura concluída (H4, L7). */
sealed interface GoalOutcome {
    data object Saved : GoalOutcome

    /** 409 `learner_has_no_level`: nada foi gravado e a abertura volta à S-02. */
    data object NoLevel : GoalOutcome

    data class Failed(
        val offline: Boolean,
    ) : GoalOutcome
}

/**
 * Primeira abertura (Teste de nível, H1, H3, H4 e L7): a rota da abertura, o "Sou iniciante" e a meta da S-04.
 *
 * - Rota ([resolveRoute]): primeira abertura concluída guardada no aparelho vai para Hoje sem rede (ela nunca
 *   volta atrás); o aparelho com aluno de antes desta versão conta como concluído ([stored]). Senão, o aluno que nasceu agora (201) e ainda não tem nível guardado vai direto à S-02; os
 *   outros, pela resposta de `GET /v1/progress` ([OpeningRules]), e sem resposta, pelo nível guardado. Cada
 *   resposta fica guardada ([store]); só o servidor dizendo "sem nível" apaga o nível guardado.
 * - "Sou iniciante" ([chooseBeginner]): 200 grava A1; 409 `learner_has_level` segue com o nível que veio e
 *   decide entre S-04 e Hoje pelo progresso (sem resposta dele, a S-04).
 * - Meta da S-04 ([completeOnboarding]): o corpo vem de [goalRequest] e quem chama reenvia o mesmo no "Tentar
 *   de novo" (o pedido é idempotente). A resposta vai para a meta diária ([onProgressSaved]).
 */
class OnboardingRepository(
    private val remote: OnboardingRemote,
    private val store: OnboardingStore,
    private val isOnline: () -> Boolean,
    /** A meta diária do app recebe o progresso gravado pela S-04. */
    private val onProgressSaved: (ProgressDto) -> Unit = {},
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    /**
     * Os objetivos da S-44 na última resposta de `GET /v1/progress` deste processo (`learning_goals`), para o balão
     * da S-04 quando o aparelho não guardou as respostas (spec H5). `null` sem resposta ou sem objetivo.
     */
    var serverLearningGoals: Set<LearningGoal>? = null
        private set

    /**
     * O período de treino da S-44 na última resposta de `GET /v1/progress` deste processo (`practice_period`), para o
     * horário sugerido na S-21 aberta pela S-43 quando o aparelho não guardou as respostas (spec H5). `null` sem
     * resposta.
     */
    var serverPracticePeriod: PracticePeriod? = null
        private set

    suspend fun resolveRoute(): RouteResolution {
        val stored = stored()
        if (stored.completed) return RouteResolution.Resolved(OpeningRoute.Today)
        if (!isOnline()) return RouteResolution.Unresolved(offline = true, lastKnownLevel = stored.level)
        when (val learner = remote.learnerIsNew()) {
            is ApiResult.Failure -> return unresolved(learner.error, stored.level)
            is ApiResult.Success ->
                // O atalho do 201 vale só enquanto o aparelho não guardou nível: depois do "Sou iniciante" nesta
                // mesma execução, quem decide é o progresso (L2, L7), e o atalho não grava nada.
                if (learner.value && stored.level == null) return RouteResolution.Resolved(OpeningRoute.Welcome)
        }
        return when (val progress = remote.progress()) {
            is ApiResult.Success -> {
                serverLearningGoals = LearningGoal.fromApi(progress.value.learningGoals)
                serverPracticePeriod = PracticePeriod.fromApi(progress.value.practicePeriod)
                val route =
                    OpeningRules.routeOf(progress.value)
                        ?: return RouteResolution.Unresolved(offline = false, lastKnownLevel = stored.level)
                if (route == OpeningRoute.Welcome) forgetLevel() else remember(route)
                RouteResolution.Resolved(route)
            }
            is ApiResult.Failure -> unresolved(progress.error, stored.level)
        }
    }

    /** O nível guardado da última resposta, com a primeira abertura por concluir. */
    suspend fun lastKnownLevel(): PlacementLevel? = stored().takeUnless { it.completed }?.level

    suspend fun chooseBeginner(): BeginnerOutcome {
        if (!isOnline()) return BeginnerOutcome.Failed(offline = true)
        return when (val result = remote.chooseBeginner()) {
            is ApiResult.Success -> {
                val level = PlacementLevel.fromApi(result.value) ?: return BeginnerOutcome.Failed(offline = false)
                remember(OpeningRoute.LevelResult(level))
                BeginnerOutcome.Saved(level)
            }
            is ApiResult.Failure -> {
                val error = result.error
                if (error is ApiError.Http && error.status == HTTP_CONFLICT && error.code == LEARNER_HAS_LEVEL) {
                    alreadyHasLevel(PlacementLevel.fromApi(error.cefrLevel))
                } else {
                    BeginnerOutcome.Failed(offline = error.isOffline())
                }
            }
        }
    }

    /** O corpo da meta da S-04: a meta, o fuso do celular (fora da base IANA, sem ele) e a primeira abertura. */
    fun goalRequest(goal: Int): ProgressSettingsRequestDto =
        ProgressSettingsRequestDto.onboardingGoal(dailyGoal = goal, timezone = DailyGoalRules.ianaZoneOrNull(zone()))

    suspend fun completeOnboarding(request: ProgressSettingsRequestDto): GoalOutcome {
        if (!isOnline()) return GoalOutcome.Failed(offline = true)
        return when (val result = remote.completeOnboarding(request)) {
            is ApiResult.Success -> {
                remember(OpeningRoute.Today)
                onProgressSaved(result.value)
                GoalOutcome.Saved
            }
            is ApiResult.Failure -> {
                val error = result.error
                if (error is ApiError.Http && error.status == HTTP_CONFLICT && error.code == LEARNER_HAS_NO_LEVEL) {
                    forgetLevel()
                    GoalOutcome.NoLevel
                } else {
                    GoalOutcome.Failed(offline = error.isOffline())
                }
            }
        }
    }

    /**
     * O teste de nível terminou com [level] já gravado no servidor: o aparelho guarda, e o app fechado antes de
     * gravar a meta volta à S-04 com ele (L2). O teste em si nunca é guardado.
     */
    suspend fun rememberLevel(level: PlacementLevel) {
        remember(OpeningRoute.LevelResult(level))
    }

    /**
     * 409 `learner_has_level` ao começar o teste ou no "Sou iniciante": a S-04 com o nível, ou Hoje se a primeira
     * abertura já foi concluída (L7), e o aparelho guarda a rota. Sem resposta do progresso, segue com o [level]
     * do 409; sem ele também, `null`.
     */
    suspend fun routeForExistingLevel(level: PlacementLevel?): OpeningRoute? {
        val progress = (remote.progress() as? ApiResult.Success)?.value
        if (progress != null) {
            serverLearningGoals = LearningGoal.fromApi(progress.learningGoals)
            serverPracticePeriod = PracticePeriod.fromApi(progress.practicePeriod)
        }
        val route = progress?.let(OpeningRules::routeOf)
        val resolved =
            when (route) {
                OpeningRoute.Today, is OpeningRoute.LevelResult -> route
                // Sem resposta do progresso (ou uma que contradiz o 409): segue com o nível do 409.
                else -> level?.let(OpeningRoute::LevelResult)
            } ?: return null
        remember(resolved)
        return resolved
    }

    /** 409 `learner_has_level` no "Sou iniciante": o progresso diz se a primeira abertura já foi concluída (L7). */
    private suspend fun alreadyHasLevel(level: PlacementLevel?): BeginnerOutcome =
        when (val route = routeForExistingLevel(level)) {
            OpeningRoute.Today -> BeginnerOutcome.AlreadyCompleted
            is OpeningRoute.LevelResult -> BeginnerOutcome.Saved(route.level)
            else -> BeginnerOutcome.Failed(offline = !isOnline())
        }

    private fun unresolved(
        error: ApiError,
        level: PlacementLevel?,
    ): RouteResolution = RouteResolution.Unresolved(offline = error.isOffline(), lastKnownLevel = level)

    /**
     * Guarda a rota que o servidor confirmou. A S-02 não passa por aqui: mostrar a S-02 nunca apaga um nível
     * guardado (o atalho do 201, o voltar da S-03 e as aberturas sem resposta deixam o aparelho como está).
     */
    private suspend fun remember(route: OpeningRoute) {
        when (route) {
            OpeningRoute.Welcome -> Unit
            is OpeningRoute.LevelResult -> store.write(StoredOnboarding(level = route.level))
            OpeningRoute.Today -> store.write(stored().copy(completed = true))
        }
    }

    /**
     * O estado guardado. Na primeira leitura desta versão (nada guardado ainda), o aparelho que já tinha token
     * do aluno anônimo é de antes do teste de nível e conta como primeira abertura concluída: Hoje, mesmo sem
     * rede ou com o servidor lento, sem S-02 nem S-40 (decisão do dono, 02d2 C4). A instalação nova grava o
     * estado vazio já aqui, antes de o token dela nascer, e por isso nunca cai nessa regra.
     */
    private suspend fun stored(): StoredOnboarding {
        store.read()?.let { return it }
        val initial = StoredOnboarding(completed = remote.learnerSavedBeforeThisProcess())
        store.write(initial)
        return initial
    }

    /**
     * O servidor respondeu que o aluno não tem nível (`cefr_level` nulo no progresso ou 409
     * `learner_has_no_level`): o nível guardado era de outra resposta e deixa de valer.
     */
    private suspend fun forgetLevel() {
        store.write(StoredOnboarding())
    }

    private fun ApiError.isOffline(): Boolean = this == ApiError.Network && !isOnline()

    private companion object {
        const val HTTP_CONFLICT = 409
        const val LEARNER_HAS_LEVEL = "learner_has_level"
        const val LEARNER_HAS_NO_LEVEL = "learner_has_no_level"
    }
}
