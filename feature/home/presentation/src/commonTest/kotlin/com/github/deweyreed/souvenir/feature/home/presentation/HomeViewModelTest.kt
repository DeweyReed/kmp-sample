package com.github.deweyreed.souvenir.feature.home.presentation

import androidx.lifecycle.viewModelScope
import com.github.deweyreed.souvenir.base.api.Pagination
import com.github.deweyreed.souvenir.feature.home.api.ArticleEntity
import com.github.deweyreed.souvenir.feature.home.api.ArticleRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val applicationScope = CoroutineScope(SupervisorJob() + testDispatcher)
    private val article = ArticleEntity(
        id = 1L,
        title = "Article",
        imageUrl = "https://example.com/images/1",
        summary = "Summary",
        url = "https://example.com/articles/1",
        publishedAt = Instant.parse("2026-01-01T00:00:00Z"),
        updatedAt = Instant.parse("2026-01-02T00:00:00Z"),
        isFavorite = false,
    )
    private lateinit var repository: FakeArticleRepository
    private lateinit var viewModel: HomeViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeArticleRepository()
        viewModel = HomeViewModel(repository = repository, applicationScope = applicationScope)
    }

    @AfterTest
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        applicationScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `load collects pagination items`() = runTest {
        viewModel.load()
        advanceUntilIdle()

        val items = listOf(
            ArticleEntity(
                id = 1L,
                title = "Title 1",
                imageUrl = "Image 1",
                summary = "Summary 1",
                url = "https://example.com/articles/1",
                publishedAt = Instant.parse("2026-01-01T00:00:00Z"),
                updatedAt = Instant.parse("2026-01-02T00:00:00Z"),
                isFavorite = false,
            ),
            ArticleEntity(
                id = 2L,
                title = "Title 2",
                imageUrl = "Image 2",
                summary = "Summary 2",
                url = "https://example.com/articles/2",
                publishedAt = Instant.parse("2026-01-01T00:00:00Z"),
                updatedAt = Instant.parse("2026-01-02T00:00:00Z"),
                isFavorite = false,
            ),
        )
        repository.itemsFlow.value = items
        advanceUntilIdle()

        assertEquals(items, viewModel.uiState.value.articles)
    }

    @Test
    fun `cached items become ready after initial wait while refresh is pending`() = runTest {
        val cachedItems = listOf(
            ArticleEntity(
                id = 1L,
                title = "Cached",
                imageUrl = "Cached image",
                summary = "Cached summary",
                url = "https://example.com/articles/1",
                publishedAt = Instant.parse("2026-01-01T00:00:00Z"),
                updatedAt = Instant.parse("2026-01-02T00:00:00Z"),
                isFavorite = false,
            ),
        )
        repository.itemsFlow.value = cachedItems
        repository.suspendRefresh = true

        viewModel.load()
        runCurrent()

        try {
            assertTrue(repository.refreshStarted.isCompleted)
            assertEquals(cachedItems, viewModel.uiState.value.articles)
            assertFalse(viewModel.uiState.value.isInitialContentReady)

            advanceTimeBy(999.milliseconds)
            runCurrent()
            assertFalse(viewModel.uiState.value.isInitialContentReady)

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertTrue(viewModel.uiState.value.isInitialContentReady)
        } finally {
            repository.finishRefresh.complete(Unit)
        }
        advanceUntilIdle()
    }

    @Test
    fun `load refreshes only once`() = runTest {
        viewModel.load()
        viewModel.load()
        advanceUntilIdle()

        assertEquals(1, repository.refreshItemsCallCount)
    }

    @Test
    fun `onAction LoadMoreItems should call loadMore on pagination`() = runTest {
        viewModel.load()
        advanceUntilIdle()

        viewModel.onAction(HomeAction.LoadMoreItems)
        advanceUntilIdle()

        assertTrue(repository.loadMoreCalled)
    }

    @Test
    fun `heart saves and removes the article without changing feed order`() = runTest {
        val other = article.copy(id = 2L, title = "Other article")
        val saved = article.copy(isFavorite = true)
        repository.itemsFlow.value = listOf(other, article)
        viewModel.load()
        advanceUntilIdle()

        viewModel.onAction(HomeAction.ToggleFavorite(article))
        advanceUntilIdle()

        assertEquals(listOf(other, saved), viewModel.uiState.value.articles)

        viewModel.onAction(HomeAction.ToggleFavorite(saved))
        advanceUntilIdle()

        assertEquals(listOf(other, article), viewModel.uiState.value.articles)
    }

    @Test
    fun `heart saves the article after Home is cleared`() = runTest {
        repository.itemsFlow.value = listOf(article)

        viewModel.onAction(HomeAction.ToggleFavorite(article))
        viewModel.viewModelScope.cancel()
        advanceUntilIdle()

        assertEquals(listOf(article.copy(isFavorite = true)), repository.itemsFlow.value)
    }

    private class FakeArticleRepository : ArticleRepository {
        val itemsFlow =
            MutableStateFlow<List<ArticleEntity>>(emptyList())
        var refreshItemsCallCount = 0
        var suspendRefresh = false
        val refreshStarted = CompletableDeferred<Unit>()
        val finishRefresh = CompletableDeferred<Unit>()
        var loadMoreCalled = false

        override fun getItemsPagination(): Pagination<ArticleEntity> {
            return Pagination(
                flow = itemsFlow,
                loadMore = { loadMoreCalled = true }
            )
        }

        override fun getItemFlow(id: Long): Flow<ArticleEntity?> {
            error("Not used")
        }

        override suspend fun refreshItems() {
            refreshItemsCallCount++
            refreshStarted.complete(Unit)
            if (suspendRefresh) {
                finishRefresh.await()
            }
        }

        override fun getFavoritesFlow(): Flow<List<ArticleEntity>> {
            error("Not used")
        }

        override suspend fun saveFavorite(article: ArticleEntity) {
            itemsFlow.value = itemsFlow.value.map {
                if (it.id == article.id) {
                    it.copy(isFavorite = true)
                } else {
                    it
                }
            }
        }

        override suspend fun removeFavorite(id: Long): (suspend () -> Unit)? {
            itemsFlow.value = itemsFlow.value.map {
                if (it.id == id) {
                    it.copy(isFavorite = false)
                } else {
                    it
                }
            }
            return null
        }
    }
}
