package com.moonglish.app.feature.lesson

import kotlin.math.abs

/** Cada uma das duas bolinhas da barra de tempo da S-09 (P36a). */
enum class LoopHandle {
    START,
    END,
}

/**
 * Pedaço escolhido (`loop_range`, CONTEXT.md): o intervalo do trecho, em milissegundos, que repete
 * na etapa em que foi escolhido (P36c, P36d). Com as duas bolinhas nas pontas vale o trecho inteiro
 * e não há pedaço: o estado da lição guarda `null` (P36a, P36e).
 */
data class LoopRange(
    val startMs: Long,
    val endMs: Long,
) {
    fun valueOf(handle: LoopHandle): Long =
        when (handle) {
            LoopHandle.START -> startMs
            LoopHandle.END -> endMs
        }

    /** [positionMs] fora do pedaço: Tocar começa do início dele (estados.md seção 10). */
    operator fun contains(positionMs: Long): Boolean = positionMs in startMs until endMs

    internal companion object {
        /** Mínimo entre as bolinhas (P36e). */
        const val MIN_MS = 1_000L

        /** Bolinha solta a menos disto da sua ponta encaixa nela (P36e). */
        const val SNAP_MS = 300L

        /** Passo do controle ajustável no leitor de tela, no acesso por interruptor e no teclado (P36g). */
        const val STEP_MS = 500L

        /** As bolinhas nas pontas de um trecho de [durationMs]: o trecho inteiro. */
        fun whole(durationMs: Long): LoopRange = LoopRange(0, durationMs)
    }
}

/** Onde está a bolinha [handle] num trecho de [durationMs]; sem pedaço, nas pontas. */
fun LoopRange?.handleMs(
    handle: LoopHandle,
    durationMs: Long,
): Long = (this ?: LoopRange.whole(durationMs)).valueOf(handle)

/** Sem pedaço quando as duas bolinhas estão nas pontas (P36e). */
internal fun LoopRange.orNullIfWhole(durationMs: Long): LoopRange? = takeUnless { startMs <= 0 && endMs >= durationMs }

/**
 * A bolinha [handle] levada a [positionMs], sem sair do trecho e parando a 1 s da outra: não empurra
 * a outra nem passa por ela (P36e).
 */
internal fun LoopRange.moved(
    handle: LoopHandle,
    positionMs: Long,
    durationMs: Long,
): LoopRange =
    when (handle) {
        LoopHandle.START -> copy(startMs = positionMs.coerceIn(0, (endMs - LoopRange.MIN_MS).coerceAtLeast(0)))
        LoopHandle.END -> copy(endMs = positionMs.coerceIn((startMs + LoopRange.MIN_MS).coerceAtMost(durationMs), durationMs))
    }

/** Ímã (P36e): a bolinha a menos de 0,3 s da sua ponta vai até ela. Devolve `null` se não encaixou. */
internal fun LoopRange.snapped(
    handle: LoopHandle,
    durationMs: Long,
): LoopRange? =
    when (handle) {
        LoopHandle.START -> if (startMs in 1 until LoopRange.SNAP_MS) copy(startMs = 0) else null
        LoopHandle.END -> if (durationMs - endMs in 1 until LoopRange.SNAP_MS) copy(endMs = durationMs) else null
    }

/**
 * Um passo de 0,5 s da bolinha [handle] para a frente ([forward]) ou para trás (P36g). Anda pela grade
 * de 0,5 s do trecho, para o valor anunciado ser o valor de verdade mesmo depois de um arrasto; respeita
 * o mínimo de 1 s e o encaixe: um passo que para a menos de 0,3 s da ponta vai até ela. Na ponta, ou
 * encostada na outra bolinha, o passo não muda nada.
 */
internal fun LoopRange.stepped(
    handle: LoopHandle,
    forward: Boolean,
    durationMs: Long,
): LoopRange {
    val tip = if (handle == LoopHandle.START) 0L else durationMs
    var next = gridNeighbor(valueOf(handle), forward)
    // Um ponto da grade dentro do ímã da ponta: na direção da ponta, vai até ela; na direção
    // contrária, pula para o próximo ponto da grade (senão o ímã devolveria a bolinha para a ponta).
    while (abs(next - tip) in 1 until LoopRange.SNAP_MS) {
        val towardTip = (next < valueOf(handle)) == (tip < valueOf(handle))
        next = if (towardTip) tip else gridNeighbor(next, forward)
    }
    return moved(handle, next, durationMs)
}

private fun gridNeighbor(
    valueMs: Long,
    forward: Boolean,
): Long =
    if (forward) {
        (valueMs / LoopRange.STEP_MS + 1) * LoopRange.STEP_MS
    } else {
        // O ponto da grade logo antes de [valueMs] (ceil - 1).
        ((valueMs + LoopRange.STEP_MS - 1) / LoopRange.STEP_MS - 1) * LoopRange.STEP_MS
    }
