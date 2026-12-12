package com.moonglish.app.analytics

/**
 * Eventos do Teste de nível (spec, seção 8; estados.md, seção 13), só com o consentimento dado na S-40
 * (ADR-0001, item `analytics_consent_item_placement`) e sem dado pessoal. As respostas de cada item nunca
 * saem: nem a alternativa escolhida, nem o item, nem o id do teste.
 */
object PlacementEvents {
    /**
     * O item 1 chegou e aparece na S-03 (não no toque em "Começar", para respeitar a resposta da S-40). Uma vez
     * por visita à S-03: o teste que recomeça sozinho depois de um 409 não conta de novo. Sem propriedades.
     */
    const val PLACEMENT_STARTED = "placement_started"

    /** A S-04 abriu depois do fim do teste, com [PROP_CEFR_LEVEL] e [PROP_STOPPED_EARLY]. */
    const val PLACEMENT_COMPLETED = "placement_completed"

    /** A API confirmou o A1 depois de "Sou iniciante, começar do A1" e da confirmação (H3, L4). */
    const val PLACEMENT_BEGINNER_CHOSEN = "placement_beginner_chosen"

    /** O nível que o servidor deu (A1 a B2). */
    const val PROP_CEFR_LEVEL = "cefr_level"

    /** O teste acabou antes do 8º item (o aluno errou os 2 itens de um nível). */
    const val PROP_STOPPED_EARLY = "stopped_early"
}
