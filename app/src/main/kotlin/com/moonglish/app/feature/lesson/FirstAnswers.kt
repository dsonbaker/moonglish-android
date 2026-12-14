package com.moonglish.app.feature.lesson

import com.moonglish.app.data.progress.AnsweredExercisesStore
import com.moonglish.app.data.progress.DataStoreAnsweredExercisesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/**
 * Os exercícios já respondidos no aparelho (identidade nova, 08b, R4.5, decisão do dono): só a primeira resposta a
 * cada exercício conta para as seguidas ([CorrectInARow]). Responder de novo, numa lição refeita, um exercício já
 * respondido não soma nem zera. O exercício é o `id` que a API manda. Fica só no aparelho: nada vai para a API,
 * evento ou log.
 */
interface FirstAnswers {
    /**
     * A primeira tentativa a [exerciseId] nesta visita à lição: `true` se ele nunca tinha sido respondido no
     * aparelho (a resposta conta para as seguidas), e daqui em diante ele fica como respondido. Espera a leitura do
     * que estava guardado.
     */
    suspend fun markAnswered(exerciseId: String): Boolean

    companion object {
        /** Só na memória (testes e telas sem o aparelho guardando): começa sem nenhum respondido. */
        fun inMemory(): FirstAnswers = DeviceFirstAnswers(store = null, scope = null)
    }
}

/**
 * [FirstAnswers] na memória do processo, lido do [store] quando o app abre e gravado nele a cada exercício novo,
 * em [scope] ([OnDeviceValue]). Guarda os [MAX_ANSWERED] mais recentes: passando disso, sai o mais antigo.
 */
class DeviceFirstAnswers(
    store: AnsweredExercisesStore?,
    scope: CoroutineScope?,
) : FirstAnswers {
    private val answered =
        OnDeviceValue(
            initial = emptyList(),
            read = store?.let { it::read },
            write = store?.let { it::write },
            scope = scope,
        )

    /** A leitura do que estava guardado (para os testes esperarem por ela). */
    val loaded: Job? get() = answered.loaded

    /** A gravação mais recente (para os testes esperarem por ela). */
    internal val lastWrite: Job? get() = answered.lastWrite

    override suspend fun markAnswered(exerciseId: String): Boolean =
        answered.update { ids ->
            when {
                exerciseId in ids -> ids to false
                // Um id que não dá para guardar conta como novo e não entra na lista.
                !DataStoreAnsweredExercisesStore.isStorable(exerciseId) -> ids to true
                else -> (ids + exerciseId).takeLast(MAX_ANSWERED) to true
            }
        }

    /** Os ids guardados agora, do mais antigo ao mais novo (para os testes). */
    internal suspend fun answeredIds(): List<String> = answered.get()

    companion object {
        /**
         * Quantos exercícios o aparelho lembra. Cada lição tem 2: são 2.500 lições, mais que o catálogo de hoje;
         * com ids de 36 caracteres, uns 185 KB no pior caso, lidos uma vez quando o app abre.
         */
        const val MAX_ANSWERED: Int = 5_000
    }
}
