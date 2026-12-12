package com.moonglish.app.data.onboarding

import com.moonglish.app.data.network.ProgressDto

/**
 * Nível do aluno (`learner.cefr_level`, CONTEXT.md): o nível em que o feed de Hoje começa, definido pelo teste
 * de nível ou por "Sou iniciante". Os mesmos valores de `PlacementLevel` do contrato, de A1 a B2 (D-05).
 */
enum class PlacementLevel {
    A1,
    A2,
    B1,
    B2,
    ;

    companion object {
        /** O valor da API; fora de A1 a B2 (ou nulo), `null`. */
        fun fromApi(value: String?): PlacementLevel? = entries.firstOrNull { it.name == value }
    }
}

/** A primeira tela do app na abertura (Teste de nível, decisão L7). */
sealed interface OpeningRoute {
    /** S-02 Boas-vindas: o aluno ainda não tem nível. */
    data object Welcome : OpeningRoute

    /** S-04 Resultado do nível, com a meta 3 marcada: tem nível e a primeira abertura não foi concluída. */
    data class LevelResult(
        val level: PlacementLevel,
    ) : OpeningRoute

    /** Hoje: primeira abertura concluída (inclusive os alunos que já existiam antes do teste, com A2). */
    data object Today : OpeningRoute
}

/** A regra da L7 sobre a resposta de `GET /v1/progress`. */
object OpeningRules {
    /**
     * `onboarding_completed` true vai para Hoje; sem nível, S-02; com nível e false, S-04. Sem o campo (servidor
     * de antes do teste de nível), Hoje, como antes. Um nível fora de A1 a B2 com a primeira abertura por
     * concluir é resposta fora do contrato: `null`.
     */
    fun routeOf(progress: ProgressDto): OpeningRoute? {
        if (progress.onboardingCompleted != false) return OpeningRoute.Today
        val level = progress.cefrLevel ?: return OpeningRoute.Welcome
        return PlacementLevel.fromApi(level)?.let(OpeningRoute::LevelResult)
    }
}
