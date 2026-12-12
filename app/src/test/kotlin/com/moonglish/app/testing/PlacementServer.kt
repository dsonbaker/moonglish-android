package com.moonglish.app.testing

import com.moonglish.app.data.network.ChoiceOptionDto
import com.moonglish.app.data.network.CreditDto
import com.moonglish.app.data.network.LearnerLevelDto
import com.moonglish.app.data.network.PlacementAnswerRequestDto
import com.moonglish.app.data.network.PlacementClipDto
import com.moonglish.app.data.network.PlacementDto
import com.moonglish.app.data.network.PlacementItemDto
import com.moonglish.app.data.network.PlacementResultDto
import com.moonglish.app.data.network.PlaybackDto
import com.moonglish.app.data.network.ProgressDto
import java.io.IOException

/**
 * O servidor do teste de nível sobre a [FakeMoonglishApi], com a regra do contrato (`/v1/placement`, R1.2): até 8
 * itens, 2 por nível de A1 a B2; errou os 2 de um nível, o teste para ali; o nível é o último com pelo menos 1
 * acerto (A1 sem nenhum). A alternativa certa de cada item é a primeira ([correctOptionId]); ela nunca vai na
 * resposta. Repetir a última resposta devolve a mesma resposta (reenvio); outro item responde 409
 * `placement_item_not_current`; teste terminado ou descartado, 409 `placement_finished`. Começar de novo descarta
 * o teste em andamento; o aluno com nível recebe 409 `learner_has_level`. O "Sou iniciante" grava A1 e descarta.
 */
class PlacementServer(
    private val api: FakeMoonglishApi,
) {
    /** `learner.cefr_level`. */
    var level: String? = null

    /** `onboarding_completed` do progresso. */
    var onboardingCompleted = false

    /** Quando a reprodução assinada de cada item vence. */
    var expiresAt: String = PLAYBACK_EXPIRES_AT.toString()

    /** Só a próxima resposta (de qualquer chamada) falha antes de chegar ao servidor. */
    var failNextAnswerBeforeServer: Exception? = null

    /** A próxima resposta chega ao servidor, que grava, mas a resposta se perde no caminho. */
    var loseNextAnswerResponse = false

    private var sequence = 0
    private var currentId: String? = null
    private var position = 0
    private var finished = false
    private val correct = mutableListOf<Boolean>()
    private var last: Pair<PlacementAnswerRequestDto, PlacementDto>? = null

    /** Os testes começados, na ordem. */
    val started = mutableListOf<String>()

    fun install(): PlacementServer {
        api.placementResponse = ::start
        api.placementAnswerResponse = ::answer
        api.beginnerResponse = {
            if (level != null) throw problemError(409, "learner_has_level", level)
            level = "A1"
            currentId = null
            LearnerLevelDto("A1")
        }
        api.progressResponse = ::progress
        return this
    }

    fun progress(): ProgressDto = progressDto(cefrLevel = level, completed = onboardingCompleted)

    private fun start(): PlacementDto {
        level?.let { throw problemError(409, "learner_has_level", it) }
        sequence++
        val id = placementId(sequence)
        started += id
        currentId = id
        position = 1
        finished = false
        correct.clear()
        last = null
        return PlacementDto(id = id, status = "in_progress", item = item(1))
    }

    private fun answer(call: FakeMoonglishApi.PlacementAnswerCall): PlacementDto {
        failNextAnswerBeforeServer?.let {
            failNextAnswerBeforeServer = null
            throw it
        }
        val id = call.placementId
        if (id !in started) throw problemError(404, "not_found")
        if (id != currentId) throw problemError(409, "placement_finished")
        val request = call.request
        last?.let { (previous, response) -> if (previous == request) return response }
        if (finished) throw problemError(409, "placement_finished")
        val answeredPosition = (1..MAX_ITEMS).firstOrNull { itemId(it) == request.itemId } ?: throw problemError(422, "validation_failed")
        if (answeredPosition != position) throw problemError(409, "placement_item_not_current")
        val optionIndex =
            (0 until OPTIONS).firstOrNull { optionId(position, it) == request.optionId } ?: throw problemError(422, "validation_failed")
        correct += optionIndex == 0
        val response = next(id)
        last = request to response
        if (loseNextAnswerResponse) {
            loseNextAnswerResponse = false
            throw IOException("resposta perdida")
        }
        return response
    }

    private fun next(id: String): PlacementDto {
        val secondOfLevel = position % 2 == 0
        val bothWrong = secondOfLevel && !correct[position - 1] && !correct[position - 2]
        if (bothWrong || position == MAX_ITEMS) {
            finished = true
            val reached = position / 2
            val levelIndex = (0 until reached).lastOrNull { correct[it * 2] || correct[it * 2 + 1] } ?: 0
            level = LEVELS[levelIndex]
            return PlacementDto(
                id = id,
                status = "finished",
                result = PlacementResultDto(cefrLevel = LEVELS[levelIndex], stoppedEarly = position < MAX_ITEMS),
            )
        }
        position++
        return PlacementDto(id = id, status = "in_progress", item = item(position))
    }

    fun item(position: Int): PlacementItemDto =
        PlacementItemDto(
            id = itemId(position),
            position = position,
            maxItems = MAX_ITEMS,
            clip =
                PlacementClipDto(
                    id = clipId(position),
                    durationMs = 4_200,
                    credit =
                        CreditDto(
                            workTitle = "Curta de exemplo $position",
                            origin = "cena 1, 0:1$position",
                            attribution = "Curta fictício para testes, licença CC BY 4.0",
                        ),
                    playback = PlaybackDto(clipId = clipId(position), hlsUrl = hlsUrl(position), expiresAt = expiresAt),
                ),
            prompt = "O que ele quis dizer no trecho $position?",
            options =
                (0 until OPTIONS).map {
                    ChoiceOptionDto(
                        id = optionId(position, it),
                        text = "Alternativa ${it + 1} do trecho $position",
                    )
                },
        )

    companion object {
        const val MAX_ITEMS = 8
        const val OPTIONS = 3
        private val LEVELS = listOf("A1", "A2", "B1", "B2")

        fun placementId(sequence: Int): String = "0197c9e0-c000-7000-8000-00000000000$sequence"

        fun itemId(position: Int): String = "0197c9e0-ca00-7000-8000-00000000000$position"

        fun clipId(position: Int): String = "0197c9e0-2a00-7000-8000-00000000000$position"

        fun optionId(
            position: Int,
            index: Int,
        ): String = "0197c9e0-cb00-7000-8000-0000000000$position$index"

        /** A alternativa certa do item [position] (só o servidor falso sabe; o app nunca recebe). */
        fun correctOptionId(position: Int): String = optionId(position, 0)

        /** Uma alternativa errada do item [position]. */
        fun wrongOptionId(position: Int): String = optionId(position, 1)

        fun hlsUrl(position: Int): String = "https://stream.example.com/token-$position/manifest/video.m3u8"
    }
}
