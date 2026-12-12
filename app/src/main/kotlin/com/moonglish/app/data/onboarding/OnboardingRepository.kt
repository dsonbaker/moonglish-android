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
 *   volta atrás). Senão, o aluno que nasceu agora (201) vai direto à S-02; os outros, pela resposta de
 *   `GET /v1/progress` ([OpeningRules]). Cada resposta fica guardada ([store]).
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
    suspend fun resolveRoute(): RouteResolution {
        val stored = store.read()
        if (stored.completed) return RouteResolution.Resolved(OpeningRoute.Today)
        if (!isOnline()) return RouteResolution.Unresolved(offline = true, lastKnownLevel = stored.level)
        when (val learner = remote.learnerIsNew()) {
            is ApiResult.Failure -> return unresolved(learner.error, stored.level)
            is ApiResult.Success ->
                if (learner.value) {
                    remember(OpeningRoute.Welcome)
                    return RouteResolution.Resolved(OpeningRoute.Welcome)
                }
        }
        return when (val progress = remote.progress()) {
            is ApiResult.Success -> {
                val route =
                    OpeningRules.routeOf(progress.value)
                        ?: return RouteResolution.Unresolved(offline = false, lastKnownLevel = stored.level)
                remember(route)
                RouteResolution.Resolved(route)
            }
            is ApiResult.Failure -> unresolved(progress.error, stored.level)
        }
    }

    /** O nível guardado da última resposta, com a primeira abertura por concluir. */
    suspend fun lastKnownLevel(): PlacementLevel? = store.read().takeUnless { it.completed }?.level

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
                    remember(OpeningRoute.Welcome)
                    GoalOutcome.NoLevel
                } else {
                    GoalOutcome.Failed(offline = error.isOffline())
                }
            }
        }
    }

    /** 409 `learner_has_level`: o progresso diz se a primeira abertura já foi concluída (L7). */
    private suspend fun alreadyHasLevel(level: PlacementLevel?): BeginnerOutcome {
        val route = (remote.progress() as? ApiResult.Success)?.value?.let(OpeningRules::routeOf)
        return when (route) {
            OpeningRoute.Today -> {
                remember(OpeningRoute.Today)
                BeginnerOutcome.AlreadyCompleted
            }
            is OpeningRoute.LevelResult -> {
                remember(route)
                BeginnerOutcome.Saved(route.level)
            }
            // Sem resposta do progresso (ou uma que contradiz o 409): segue com o nível do 409.
            else -> {
                if (level == null) return BeginnerOutcome.Failed(offline = !isOnline())
                remember(OpeningRoute.LevelResult(level))
                BeginnerOutcome.Saved(level)
            }
        }
    }

    private fun unresolved(
        error: ApiError,
        level: PlacementLevel?,
    ): RouteResolution = RouteResolution.Unresolved(offline = error.isOffline(), lastKnownLevel = level)

    private suspend fun remember(route: OpeningRoute) {
        store.write(
            when (route) {
                OpeningRoute.Welcome -> StoredOnboarding()
                is OpeningRoute.LevelResult -> StoredOnboarding(level = route.level)
                OpeningRoute.Today -> store.read().copy(completed = true)
            },
        )
    }

    private fun ApiError.isOffline(): Boolean = this == ApiError.Network && !isOnline()

    private companion object {
        const val HTTP_CONFLICT = 409
        const val LEARNER_HAS_LEVEL = "learner_has_level"
        const val LEARNER_HAS_NO_LEVEL = "learner_has_no_level"
    }
}
