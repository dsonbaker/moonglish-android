package com.moonglish.app.data.learner

import com.moonglish.app.data.lessons.NetworkLessonsRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.LessonListDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.testing.FakeMoonglishApi
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import com.moonglish.app.testing.httpError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Aluno anônimo (H1): criado no primeiro uso, reusado ao reabrir, renovado sem trocar de aluno. */
class AnonymousLearnerRepositoryTest {
    private val api = FakeMoonglishApi()
    private val store = InMemoryLearnerSessionStore()
    private var now = Instant.parse("2026-11-28T12:00:00Z")
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: java.time.ZoneId?) = this

            override fun instant(): Instant = now
        }
    private var generatedIds = 0

    private fun repository() =
        LearnerRepository(
            api = api,
            store = store,
            clock = clock,
            newInstallationId = {
                generatedIds++
                "6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a6$generatedIds"
            },
        )

    @Test
    fun firstUseCreatesAnonymousLearnerWithNewInstallationId() =
        runTest {
            val token = repository().accessToken()

            assertEquals("token-1", token)
            assertEquals(1, generatedIds)
            assertEquals(listOf("6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a61"), api.anonymousRequests.map { it.installationId })
            assertEquals("6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a61", store.stored.installationId)
            assertEquals("token-1", store.stored.session?.accessToken)
            assertEquals(api.learnerId, store.stored.session?.learnerId)
        }

    @Test
    fun reopeningTheAppReusesTheSameLearnerWithoutCallingTheApi() =
        runTest {
            repository().accessToken()

            // Processo novo: outro repositório sobre o mesmo armazenamento.
            val tokenAfterReopen = repository().accessToken()

            assertEquals("token-1", tokenAfterReopen)
            assertEquals(1, api.anonymousRequests.size)
            assertEquals(1, generatedIds)
        }

    @Test
    fun expiredTokenIsRenewedWithTheSameInstallationId() =
        runTest {
            repository().accessToken()
            now = Instant.parse("2026-12-29T00:00:00Z")

            val renewed = repository().accessToken()

            assertEquals("token-2", renewed)
            assertEquals(1, generatedIds)
            assertEquals(
                listOf("6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a61", "6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a61"),
                api.anonymousRequests.map { it.installationId },
            )
        }

    @Test
    fun unauthorizedListRenewsTokenOnceAndRepeatsTheCall() =
        runTest {
            api.lessonResponses.clear()
            api.lessonResponses += { throw httpError(401) }
            api.lessonResponses += { LessonListDto(emptyList()) }
            val lessons = NetworkLessonsRepository(api, repository(), NetworkModule.json)

            val result = lessons.lessons()

            assertEquals(ApiResult.Success(emptyList<Any>()), result)
            assertEquals(listOf("Bearer token-1", "Bearer token-2"), api.authorizations)
            assertEquals(2, api.anonymousRequests.size)
            assertEquals(1, generatedIds)
        }

    @Test
    fun withoutNetworkTheLearnerIsNotCreatedAndTheIdIsKeptForTheNextTry() =
        runTest {
            api.anonymousError = IOException("sem rede")
            val lessons = NetworkLessonsRepository(api, repository(), NetworkModule.json)

            val offline = lessons.lessons()
            api.anonymousError = null
            val online = lessons.lessons()

            assertEquals(ApiResult.Failure(ApiError.Network), offline)
            assertTrue(online is ApiResult.Success)
            // A mesma instalação nas duas tentativas: o aluno nasce uma vez só no backend.
            assertEquals(1, generatedIds)
            assertEquals(
                1,
                api.anonymousRequests
                    .map { it.installationId }
                    .distinct()
                    .size,
            )
        }

    @Test
    fun serverErrorWhileCreatingTheLearnerBecomesHttpError() =
        runTest {
            api.anonymousError = httpError(500)
            val lessons = NetworkLessonsRepository(api, repository(), NetworkModule.json)

            assertEquals(ApiResult.Failure(ApiError.Http(status = 500, code = null)), lessons.lessons())
        }

    @Test
    fun secretsNeverAppearInToString() {
        val session = LearnerSession(learnerId = "aluno-123", accessToken = "segredo", expiresAt = now)
        val stored = StoredLearner(installationId = "instalacao-456", session = session)

        val printed = stored.toString()

        listOf("aluno-123", "segredo", "instalacao-456").forEach { secret ->
            assertTrue("\"$secret\" vazou em $printed", secret !in printed)
        }
    }
}
