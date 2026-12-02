package com.yaan.feature.briefing

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Briefing
import com.yaan.core.domain.repository.BriefingRepository
import com.yaan.core.domain.usecase.GetDailyBriefingUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeBriefingRepository : BriefingRepository {
    val latestFlow = MutableStateFlow<Briefing?>(null)
    var nextForDateResult: YaanResult<Briefing?> = YaanResult.Success(null)
    var onGetForDate: (suspend (LocalDate) -> YaanResult<Briefing?>)? = null
    var observeError: Throwable? = null
    var observeSubscriptions: Int = 0
    var getForDateCalls: Int = 0

    override fun observeLatestBriefing(): Flow<Briefing?> = flow {
        observeSubscriptions++
        observeError?.let { throw it }
        latestFlow.collect { emit(it) }
    }

    override suspend fun getBriefingForDate(date: LocalDate): YaanResult<Briefing?> {
        getForDateCalls++
        return onGetForDate?.invoke(date) ?: nextForDateResult
    }

    override suspend fun saveBriefing(briefing: Briefing): YaanResult<Unit> {
        latestFlow.value = briefing
        return YaanResult.Success(Unit)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BriefingViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val targetDate = LocalDate(2026, 11, 30)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleBriefing(
        id: String = "brief-1",
        summary: String = "3 commitments scheduled",
        stale: Boolean = false,
    ) = Briefing(
        id = id,
        targetDate = targetDate,
        summaryMarkdown = summary,
        cognitiveLoadScore = 42,
        preparedAt = Instant.fromEpochMilliseconds(1_700_000_000_000L),
        isOfflineStale = stale,
    )

    @Test
    fun `initial observation populates briefing and clears loading`() = runTest(testDispatcher) {
        val repository = FakeBriefingRepository()
        val initial = sampleBriefing()
        repository.latestFlow.value = initial

        val viewModel = BriefingViewModel(
            getDailyBriefingUseCase = GetDailyBriefingUseCase(repository),
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            todayDate = { targetDate },
        )

        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(initial, state.briefing)
        assertFalse(state.isLoading)
        assertFalse(state.isStale)
        assertNull(state.errorMessage)
    }

    @Test
    fun `refresh sets loading true while pending and updates briefing on success`() = runTest(testDispatcher) {
        val repository = FakeBriefingRepository()
        val initial = sampleBriefing(id = "brief-1", summary = "Initial", stale = true)
        val refreshed = sampleBriefing(id = "brief-2", summary = "Refreshed", stale = false)
        repository.latestFlow.value = initial

        val gate = CompletableDeferred<YaanResult<Briefing?>>()
        repository.onGetForDate = { gate.await() }

        val viewModel = BriefingViewModel(
            getDailyBriefingUseCase = GetDailyBriefingUseCase(repository),
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            todayDate = { targetDate },
        )
        advanceUntilIdle()
        assertFalse(viewModel.state.value.isLoading)
        assertTrue(viewModel.state.value.isStale)

        viewModel.onIntent(BriefingIntent.Refresh)
        assertTrue(viewModel.state.value.isLoading)
        assertNull(viewModel.state.value.errorMessage)

        gate.complete(YaanResult.Success(refreshed))
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(refreshed, state.briefing)
        assertFalse(state.isLoading)
        assertFalse(state.isStale)
        assertNull(state.errorMessage)
        assertEquals(1, repository.getForDateCalls)
    }

    @Test
    fun `refresh surfaces structured error message on failure and DismissError clears it`() = runTest(testDispatcher) {
        val repository = FakeBriefingRepository()
        val initial = sampleBriefing(id = "brief-1", summary = "Cached")
        repository.latestFlow.value = initial
        repository.nextForDateResult = YaanResult.Failure(
            YaanError.NetworkError("Relay timeout while fetching briefing", statusCode = 504)
        )

        val viewModel = BriefingViewModel(
            getDailyBriefingUseCase = GetDailyBriefingUseCase(repository),
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            todayDate = { targetDate },
        )
        advanceUntilIdle()

        viewModel.onIntent(BriefingIntent.Refresh)
        advanceUntilIdle()

        val failedState = viewModel.state.value
        assertFalse(failedState.isLoading)
        assertEquals(initial, failedState.briefing)
        assertEquals("Relay timeout while fetching briefing", failedState.errorMessage)

        viewModel.onIntent(BriefingIntent.DismissError)
        assertNull(viewModel.state.value.errorMessage)
    }

    @Test
    fun `observation stream exception surfaces error and refresh re-observes when recovered`() = runTest(testDispatcher) {
        val repository = FakeBriefingRepository()
        repository.observeError = IllegalStateException("Encrypted vault locked")

        val viewModel = BriefingViewModel(
            getDailyBriefingUseCase = GetDailyBriefingUseCase(repository),
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            todayDate = { targetDate },
        )
        advanceUntilIdle()

        assertFalse(viewModel.state.value.isLoading)
        assertEquals("Encrypted vault locked", viewModel.state.value.errorMessage)
        assertEquals(1, repository.observeSubscriptions)

        // Recover stream and trigger refresh
        val recovered = sampleBriefing(id = "brief-recovered", summary = "Recovered")
        repository.observeError = null
        repository.latestFlow.value = recovered
        repository.nextForDateResult = YaanResult.Success(null)

        viewModel.onIntent(BriefingIntent.Refresh)
        advanceUntilIdle()

        assertEquals(2, repository.observeSubscriptions)
        assertEquals(recovered, viewModel.state.value.briefing)
        assertFalse(viewModel.state.value.isLoading)
        assertNull(viewModel.state.value.errorMessage)
    }
}
