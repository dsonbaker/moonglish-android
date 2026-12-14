package com.moonglish.app.feature.today

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Onde está o +1 dia de uma visita à S-11 (06e). */
enum class StreakDayUpPhase {
    /** A S-11 da visita está na tela, com a sequência subindo: o +1 dia aparece quando ela fechar. */
    OWED,

    /** Pelo botão da S-11: aparece por cima dela, e "Continuar" segue para onde o botão levaria. */
    OVER_S11,

    /** A S-11 saiu sem o botão (deslize, outra aba, última lição): aparece por cima do que veio; "Continuar" só fecha. */
    AFTER_S11,
}

/** O +1 dia da visita [visitId] à S-11: o que ele mostra ([request]) e onde está ([phase]). */
@Immutable
data class StreakDayUp(
    val visitId: String,
    val request: StreakDayUpRequest,
    val phase: StreakDayUpPhase,
)

/**
 * O +1 dia como estado de Hoje (06e; antes, um pedido no `onDispose` da S-11, que girar o celular, trocar de aba
 * ou mudar o tema podiam perder ou repetir). Fica no [TodayViewModel], que sobrevive à recriação da tela, e a
 * tela só exibe [current] e avisa o que aconteceu:
 *
 * - a S-11 de uma visita apareceu com a sequência subindo ([earned]): fica devido;
 * - o botão da S-11 ([fromButton]): aparece por cima dela;
 * - a S-11 na tela mudou ([onS11]), pelo estado da Lição e não pela composição: a que tinha o +1 dia devido
 *   saiu (deslize, outra aba, fim do feed), e ele aparece por cima do que veio. A mesma S-11 de novo (a tela
 *   recriada ao girar ou mudar o tema) não muda nada;
 * - "Continuar", o toque fora ou o voltar ([close]): fecha.
 *
 * Uma vez por visita: a visita cujo +1 dia já apareceu não o pede de novo. Tudo na thread principal.
 */
class StreakDayUpState {
    private val _current = MutableStateFlow<StreakDayUp?>(null)

    /** O +1 dia devido ou na tela, ou nulo. */
    val current: StateFlow<StreakDayUp?> = _current.asStateFlow()

    /** As visitas cujo +1 dia já apareceu. */
    private val shown = HashSet<String>()

    /**
     * A S-11 da visita [visitId] está na tela com a sequência subindo: o +1 dia fica devido, com [request] (a
     * semana mais nova, enquanto ainda não apareceu). Nada se ele já apareceu nesta visita ou se outro está na tela.
     */
    fun earned(
        visitId: String,
        request: StreakDayUpRequest,
    ) {
        if (visitId in shown) return
        val now = _current.value
        if (now != null && now.phase != StreakDayUpPhase.OWED) return
        _current.value = StreakDayUp(visitId, request, StreakDayUpPhase.OWED)
    }

    /**
     * O botão da S-11 da visita [visitId]: com o +1 dia devido, ele aparece por cima dela e o botão espera
     * "Continuar". Devolve se apareceu (senão, o botão segue na hora).
     */
    fun fromButton(visitId: String): Boolean {
        val now = _current.value
        if (now == null || now.visitId != visitId || now.phase != StreakDayUpPhase.OWED) return false
        shown += visitId
        _current.value = now.copy(phase = StreakDayUpPhase.OVER_S11)
        return true
    }

    /** A S-11 na tela agora é a da visita [visitId] (nula sem S-11). */
    fun onS11(visitId: String?) {
        val now = _current.value ?: return
        if (now.visitId != visitId) leave()
    }

    /** "Continuar", o toque fora ou o voltar: o +1 dia fecha. */
    fun close() {
        _current.value?.let { shown += it.visitId }
        _current.value = null
    }

    /** A S-11 do +1 dia devido (ou na tela por cima dela) saiu: ele aparece, ou continua, por cima do que veio. */
    private fun leave() {
        val now = _current.value ?: return
        if (now.phase == StreakDayUpPhase.AFTER_S11) return
        shown += now.visitId
        _current.value = now.copy(phase = StreakDayUpPhase.AFTER_S11)
    }
}

/**
 * O +1 dia para a S-11 (06e): o de agora ([current]) e o que a S-11 avisa ([onEarned], [onButton], [onClose]). Em
 * Hoje vem do [TodayViewModel]; sem ele (prévias e testes da S-11 sozinha), de um [StreakDayUpState] da tela.
 */
@Immutable
class StreakDayUpSlot(
    val current: StreakDayUp?,
    val onEarned: (visitId: String, request: StreakDayUpRequest) -> Unit,
    val onButton: (visitId: String) -> Unit,
    val onClose: () -> Unit,
)

/** O slot do +1 dia de [state]: na tela, com o estado lido dele. */
@Composable
internal fun rememberStreakDayUpSlot(state: StreakDayUpState = remember { StreakDayUpState() }): StreakDayUpSlot {
    val current by state.current.collectAsStateWithLifecycle()
    return remember(state, current) { StreakDayUpSlot(current, state::earned, state::fromButton, state::close) }
}
