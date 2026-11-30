package com.moonglish.app.data.network

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.lessons.NetworkLessonsRepository
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP contra respostas no formato do contrato (exemplos de api/openapi.yaml): caminho,
 * corpo, cabeçalho de autorização e Problem Details (RFC 9457).
 */
class AnonymousLearnerAndLessonsApiTest {
    private val server = MockWebServer()
    private lateinit var lessons: NetworkLessonsRepository

    @Before
    fun setUp() {
        server.start()
        val api = NetworkModule.api(server.url("/").toString(), NetworkModule.okHttpClient())
        val learner = LearnerRepository(api, InMemoryLearnerSessionStore(), newInstallationId = { INSTALLATION_ID })
        lessons = NetworkLessonsRepository(api, learner, NetworkModule.json)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun json(
        code: Int,
        body: String,
        contentType: String = "application/json",
    ) = MockResponse
        .Builder()
        .code(code)
        .setHeader("Content-Type", contentType)
        .body(body)
        .build()

    @Test
    fun createsTheAnonymousLearnerAndListsLessonsWithTheToken() =
        runTest {
            server.enqueue(json(201, SESSION_201))
            server.enqueue(json(200, LESSONS_WITH_NEXT))

            val result = lessons.lessons()

            val anonymous = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
            assertEquals("POST", anonymous.method)
            assertEquals("/v1/learners/anonymous", anonymous.url.encodedPath)
            assertNull(anonymous.headers["Authorization"])
            val body = Json.parseToJsonElement(requireNotNull(anonymous.body).utf8()).jsonObject
            assertEquals(setOf("installation_id"), body.keys)
            assertEquals(INSTALLATION_ID, body.getValue("installation_id").jsonPrimitive.content)

            val list = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
            assertEquals("GET", list.method)
            assertEquals("/v1/lessons", list.url.encodedPath)
            assertEquals("Bearer token-de-exemplo-do-mock", list.headers["Authorization"])

            val lessonList = (result as ApiResult.Success).value
            assertEquals(listOf(1, 2), lessonList.map { it.position })
            assertEquals(listOf(LessonStatus.COMPLETED, LessonStatus.NEXT), lessonList.map { it.status })
            assertEquals("Curta de exemplo 3", lessonList[1].workTitle)
            assertEquals("gonna", lessonList[1].focusReduction.form)
        }

    @Test
    fun emptyListIsSuccessWithNoLessons() =
        runTest {
            server.enqueue(json(201, SESSION_201))
            server.enqueue(json(200, """{"lessons":[]}"""))

            assertEquals(ApiResult.Success(emptyList<Any>()), lessons.lessons())
        }

    @Test
    fun problemDetailsCodeIsReadFromTheErrorBody() =
        runTest {
            server.enqueue(json(201, SESSION_201))
            server.enqueue(json(500, INTERNAL_ERROR, contentType = "application/problem+json"))

            assertEquals(ApiResult.Failure(ApiError.Http(500, "internal_error")), lessons.lessons())
        }

    @Test
    fun rateLimitedWhileCreatingTheLearnerKeepsTheCode() =
        runTest {
            server.enqueue(json(429, RATE_LIMITED, contentType = "application/problem+json"))

            assertEquals(ApiResult.Failure(ApiError.Http(429, "rate_limited")), lessons.lessons())
        }

    @Test
    fun unknownFieldsAndStatusesDoNotBreakTheList() =
        runTest {
            server.enqueue(json(201, SESSION_201))
            server.enqueue(
                json(
                    200,
                    """{"lessons":[{"id":"x","position":1,"title":"t","work_title":"w","cefr_level":"A2",
                    "focus_reduction":{"id":"r","form":"gonna","full_form":"going to"},"status":"locked",
                    "campo_novo":true}],"proxima_pagina":null}""",
                ),
            )

            val list = (lessons.lessons() as ApiResult.Success).value

            assertEquals(LessonStatus.AVAILABLE, list.single().status)
        }

    @Test
    fun lessonListReadsThePosterBlurhashOrNull() =
        runTest {
            server.enqueue(json(201, SESSION_201))
            server.enqueue(
                json(
                    200,
                    """{"lessons":[
                    {"id":"a","position":1,"title":"t","work_title":"w","cefr_level":"A2",
                     "focus_reduction":{"id":"r","form":"gonna","full_form":"going to"},"status":"next",
                     "poster_blurhash":"$POSTER_BLURHASH"},
                    {"id":"b","position":2,"title":"t","work_title":"w","cefr_level":"A2",
                     "focus_reduction":{"id":"r","form":"gonna","full_form":"going to"},"status":"available",
                     "poster_blurhash":null},
                    {"id":"c","position":3,"title":"t","work_title":"w","cefr_level":"B1",
                     "focus_reduction":{"id":"r","form":"lemme","full_form":"let me"},"status":"available"}]}""",
                ),
            )

            val list = (lessons.lessons() as ApiResult.Success).value

            // P31: o BlurHash do primeiro quadro chega na lista; nulo ou ausente (cliente antigo) vira null.
            assertEquals(listOf(POSTER_BLURHASH, null, null), list.map { it.posterBlurHash })
        }

    @Test
    fun responseOutsideTheContractIsInvalidResponse() =
        runTest {
            server.enqueue(json(201, SESSION_201))
            server.enqueue(json(200, """{"licoes":[]}"""))

            assertEquals(ApiResult.Failure(ApiError.InvalidResponse), lessons.lessons())
        }

    @Test
    fun baseUrlGetsTrailingSlash() {
        assertEquals("http://127.0.0.1:4010/", NetworkModule.normalizedBaseUrl("http://127.0.0.1:4010"))
        assertEquals("http://127.0.0.1:4010/", NetworkModule.normalizedBaseUrl("http://127.0.0.1:4010/"))
    }

    private companion object {
        const val INSTALLATION_ID = "6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a6b"

        const val SESSION_201 =
            """{"learner_id":"0197c9e0-7a00-7000-8000-000000000001","access_token":"token-de-exemplo-do-mock",
            "token_type":"Bearer","expires_at":"2026-12-28T12:00:00Z"}"""

        const val LESSONS_WITH_NEXT =
            """{"lessons":[
            {"id":"0197c9e0-1a00-7000-8000-000000000002","position":1,"title":"Tenho que ir",
             "work_title":"Curta de exemplo 2","cefr_level":"A2",
             "focus_reduction":{"id":"0197c9e0-3a00-7000-8000-000000000002","form":"gotta","full_form":"got to"},
             "status":"completed"},
            {"id":"0197c9e0-1a00-7000-8000-000000000003","position":2,"title":"Vou pegar um café",
             "work_title":"Curta de exemplo 3","cefr_level":"A2",
             "focus_reduction":{"id":"0197c9e0-3a00-7000-8000-000000000003","form":"gonna","full_form":"going to"},
             "status":"next"}]}"""

        /** Exemplo `lista-com-proxima` do contrato (BlurHash 4x7, 60 caracteres). */
        const val POSTER_BLURHASH = "vzH^9RoLIpoL}rj@ayj@wcj@xtj@n\$fQj[fQs.fQR*fQoKfQj[fQs.jtjsjt"

        const val INTERNAL_ERROR =
            """{"type":"about:blank","title":"Internal Server Error","status":500,"code":"internal_error",
            "detail":"Falha inesperada. Tente de novo."}"""

        const val RATE_LIMITED =
            """{"type":"about:blank","title":"Too Many Requests","status":429,"code":"rate_limited"}"""
    }
}
