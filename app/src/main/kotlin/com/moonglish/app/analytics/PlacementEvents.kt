package com.moonglish.app.analytics

/**
 * Eventos do Teste de nível (spec, seção 8; estados.md, seção 13), só com o consentimento dado na S-40
 * (ADR-0001, item `analytics_consent_item_placement`) e sem dado pessoal. As respostas de cada item nunca
 * saem. `placement_started` e `placement_completed` chegam com o teste de escuta (ticket 03).
 */
object PlacementEvents {
    /** A API confirmou o A1 depois de "Sou iniciante, começar do A1" e da confirmação (H3, L4). */
    const val PLACEMENT_BEGINNER_CHOSEN = "placement_beginner_chosen"
}
