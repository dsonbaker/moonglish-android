package com.moonglish.app.data.placement

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.lessons.ChoiceOption
import com.moonglish.app.data.lessons.Credit
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.lessons.toPlayback
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.PlacementAnswerRequestDto
import com.moonglish.app.data.network.PlacementDto
import com.moonglish.app.data.network.PlacementItemDto
import com.moonglish.app.data.network.apiCall
import com.moonglish.app.data.onboarding.PlacementLevel
import kotlinx.serialization.json.Json
import java.time.format.DateTimeParseException

/** Trecho de um item do teste de nível: sem legenda, com obra, origem, crédito e a reprodução assinada. */
data class PlacementClip(
    val id: String,
    val durationMs: Long,
    val credit: Credit,
    val playback: Playback,
)

/**
 * Item do teste de nível (`placement_item`, CONTEXT.md): o trecho, a pergunta de sentido e as 3 alternativas,
 * na ordem de exibição. Não existe alternativa certa no app: a correção é no servidor (R1.4). O nível do item
 * também não vem para a tela (estados.md, seção 9).
 */
data class PlacementItem(
    val id: String,
    val position: Int,
    val maxItems: Int,
    val clip: PlacementClip,
    val prompt: String,
    val options: List<ChoiceOption>,
) {
    override fun toString(): String = "PlacementItem(position=$position, maxItems=$maxItems)"
}

/** O teste em andamento no servidor ([placementId]) e o item a responder. */
data class PlacementTurn(
    val placementId: String,
    val item: PlacementItem,
) {
    override fun toString(): String = "PlacementTurn(item=$item)"
}

/** `POST /v1/placement`. */
sealed interface PlacementStart {
    data class Started(
        val turn: PlacementTurn,
    ) : PlacementStart

    /** 409 `learner_has_level`: o aluno já tem nível ([level], quando veio no corpo) e não começa outro teste. */
    data class HasLevel(
        val level: PlacementLevel?,
    ) : PlacementStart

    data class Failed(
        val offline: Boolean,
    ) : PlacementStart
}

/** `POST /v1/placement/{id}/answers`. Nenhum dos casos diz se a resposta estava certa. */
sealed interface PlacementAnswer {
    data class Next(
        val turn: PlacementTurn,
    ) : PlacementAnswer

    /** O teste acabou: [level] já está gravado no aluno; [stoppedEarly] quando acabou antes do 8º item. */
    data class Finished(
        val level: PlacementLevel,
        val stoppedEarly: Boolean,
    ) : PlacementAnswer

    /**
     * O servidor não aceita esta resposta e o teste tem de recomeçar: 409 `placement_finished` (terminado ou
     * descartado) ou `placement_item_not_current`, 404 (teste que o servidor não conhece) ou 422 (item ou
     * alternativa que não são deste teste). Repetir o mesmo pedido daria o mesmo erro para sempre.
     */
    data object Restart : PlacementAnswer

    data class Failed(
        val offline: Boolean,
    ) : PlacementAnswer
}

/**
 * Teste de nível no servidor (Teste de nível, H2; contrato `/v1/placement`): começar, responder e renovar a
 * reprodução do trecho de um item. Nada fica guardado no aparelho: o teste vive só na memória de quem chama, e o
 * app fechado no meio recomeça do zero (spec H2). Sem log: nem respostas, nem ids, nem o nível.
 */
class PlacementRepository(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
    private val isOnline: () -> Boolean,
) {
    suspend fun start(): PlacementStart {
        if (!isOnline()) return PlacementStart.Failed(offline = true)
        return when (val result = apiCall(json) { learner.withAuthorization { api.createPlacement(it) } }) {
            is ApiResult.Success -> result.value.toTurn()?.let(PlacementStart::Started) ?: PlacementStart.Failed(offline = false)
            is ApiResult.Failure -> {
                val error = result.error
                if (error is ApiError.Http && error.status == HTTP_CONFLICT && error.code == LEARNER_HAS_LEVEL) {
                    PlacementStart.HasLevel(PlacementLevel.fromApi(error.cefrLevel))
                } else {
                    PlacementStart.Failed(offline = error.isOffline())
                }
            }
        }
    }

    /** Responde [itemId] com [optionId]. O "Tentar de novo" chama de novo com os mesmos valores (reenvio). */
    suspend fun answer(
        placementId: String,
        itemId: String,
        optionId: String,
    ): PlacementAnswer {
        if (!isOnline()) return PlacementAnswer.Failed(offline = true)
        val request = PlacementAnswerRequestDto(itemId = itemId, optionId = optionId)
        val result = apiCall(json) { learner.withAuthorization { api.createPlacementAnswer(it, placementId, request) } }
        return when (result) {
            is ApiResult.Success -> result.value.toAnswer() ?: PlacementAnswer.Failed(offline = false)
            is ApiResult.Failure -> {
                val error = result.error
                if (error is ApiError.Http && error.mustRestart()) {
                    PlacementAnswer.Restart
                } else {
                    PlacementAnswer.Failed(offline = error.isOffline())
                }
            }
        }
    }

    /** Reprodução assinada nova do trecho de um item (`POST /v1/clips/{id}/playback`), como na Lição. */
    suspend fun renewPlayback(clipId: String): ApiResult<Playback> =
        apiCall(json) { learner.withAuthorization { api.renewClipPlayback(it, clipId) }.toPlayback() }

    private fun ApiError.Http.mustRestart(): Boolean =
        when (status) {
            HTTP_CONFLICT -> code == PLACEMENT_FINISHED || code == PLACEMENT_ITEM_NOT_CURRENT
            HTTP_NOT_FOUND, HTTP_UNPROCESSABLE -> true
            else -> false
        }

    private fun ApiError.isOffline(): Boolean = this == ApiError.Network && !isOnline()

    /** O teste em andamento; fora do contrato (sem item, sem as 3 alternativas, data inválida), `null`. */
    private fun PlacementDto.toTurn(): PlacementTurn? {
        if (status != STATUS_IN_PROGRESS) return null
        val item = item?.toItem() ?: return null
        return PlacementTurn(placementId = id, item = item)
    }

    private fun PlacementDto.toAnswer(): PlacementAnswer? =
        when (status) {
            STATUS_IN_PROGRESS -> toTurn()?.let(PlacementAnswer::Next)
            STATUS_FINISHED -> {
                val result = result
                val level = PlacementLevel.fromApi(result?.cefrLevel)
                if (result == null || level == null) null else PlacementAnswer.Finished(level, result.stoppedEarly)
            }
            else -> null
        }

    private fun PlacementItemDto.toItem(): PlacementItem? {
        if (options.size != OPTION_COUNT || position < 1 || maxItems < position) return null
        val playback =
            try {
                clip.playback.toPlayback()
            } catch (invalid: DateTimeParseException) {
                return null
            }
        return PlacementItem(
            id = id,
            position = position,
            maxItems = maxItems,
            clip =
                PlacementClip(
                    id = clip.id,
                    durationMs = clip.durationMs,
                    credit = Credit(workTitle = clip.credit.workTitle, origin = clip.credit.origin, attribution = clip.credit.attribution),
                    playback = playback,
                ),
            prompt = prompt,
            options = options.map { ChoiceOption(id = it.id, text = it.text) },
        )
    }

    private companion object {
        const val HTTP_NOT_FOUND = 404
        const val HTTP_CONFLICT = 409
        const val HTTP_UNPROCESSABLE = 422
        const val LEARNER_HAS_LEVEL = "learner_has_level"
        const val PLACEMENT_FINISHED = "placement_finished"
        const val PLACEMENT_ITEM_NOT_CURRENT = "placement_item_not_current"
        const val STATUS_IN_PROGRESS = "in_progress"
        const val STATUS_FINISHED = "finished"
        const val OPTION_COUNT = 3
    }
}
