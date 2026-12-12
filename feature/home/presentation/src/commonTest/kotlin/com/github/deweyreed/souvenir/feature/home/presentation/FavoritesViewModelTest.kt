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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesViewModelTest {
    private val newer = ArticleEntity(
        id = 2L,
        title = "Newer save",
        imageUrl = "https://example.com/images/2",
        summary = "Summary",
        url = "https://example.com/articles/2",
        publishedAt = Instant.parse("2026-01-01T00:00:00Z"),
        updatedAt = Instant.parse("2026-01-02T00:00:00Z"),
        isFavorite = true,
    )
    private val older = newer.copy(id = 1L, title = "Older save")
    private val dispatcher = StandardTestDispatcher()
    private val applicationScope = CoroutineScope(SupervisorJob() + dispatcher)
    private lateinit var repository: FakeFavoritesRepository
    private lateinit var viewModel: FavoritesViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository = FakeFavoritesRepository(listOf(newer, older))
        viewModel = FavoritesViewModel(repository = repository, applicationScope = applicationScope)
        viewModel.load()
    }

    @AfterTest
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        applicationScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `Undo restores the removed article once`() = runTest {
        advanceUntilIdle()
        assertEquals(listOf(newer, older), viewModel.uiState.value.articles)

        viewModel.onAction(FavoritesAction.Remove(newer.id))
        advanceUntilIdle()

        assertEquals(listOf(older), viewModel.uiState.value.articles)
        val removal = assertNotNull(viewModel.uiState.value.removal)

        val undo = FavoritesAction.UndoOfferEnded(removal = removal, undoRequested = true)
        viewModel.onAction(undo)
        viewModel.onAction(undo)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.removal)
        assertEquals(listOf(newer, older), viewModel.uiState.value.articles)
        assertEquals(listOf(newer.id), repository.restoredIds)
    }

    @Test
    fun `expired Undo leaves the article removed`() = runTest {
        viewModel.onAction(FavoritesAction.Remove(newer.id))
        advanceUntilIdle()
        val removal = assertNotNull(viewModel.uiState.value.removal)

        viewModel.onAction(FavoritesAction.UndoOfferEnded(removal = removal, undoRequested = false))
        viewModel.onAction(FavoritesAction.UndoOfferEnded(removal = removal, undoRequested = true))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.removal)
        assertEquals(listOf(older), viewModel.uiState.value.articles)
    }

    @Test
    fun `a new removal tap dismisses Undo while the write is pending`() = runTest {
        viewModel.onAction(FavoritesAction.Remove(newer.id))
        advanceUntilIdle()
        val first = assertNotNull(viewModel.uiState.value.removal)

        val finishRemoval = CompletableDeferred<Unit>()
        repository.finishRemoval = finishRemoval
        viewModel.onAction(FavoritesAction.Remove(older.id))

        assertNull(viewModel.uiState.value.removal)
        finishRemoval.complete(Unit)
        advanceUntilIdle()
        val latest = assertNotNull(viewModel.uiState.value.removal)

        viewModel.onAction(FavoritesAction.UndoOfferEnded(removal = first, undoRequested = false))
        viewModel.onAction(FavoritesAction.UndoOfferEnded(removal = first, undoRequested = true))
        assertSame(latest, viewModel.uiState.value.removal)
        viewModel.onAction(FavoritesAction.UndoOfferEnded(removal = latest, undoRequested = true))
        advanceUntilIdle()

        assertEquals(listOf(older), viewModel.uiState.value.articles)
        assertEquals(listOf(older.id), repository.restoredIds)
    }

    @Test
    fun `a tap that removes nothing dismisses the visible Undo`() = runTest {
        viewModel.onAction(FavoritesAction.Remove(newer.id))
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.removal)

        viewModel.onAction(FavoritesAction.Remove(newer.id))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.removal)
        assertEquals(listOf(older), viewModel.uiState.value.articles)
    }

    @Test
    fun `a tap that removes nothing supersedes a pending removal`() = runTest {
        val finishRemoval = CompletableDeferred<Unit>()
        repository.finishRemoval = finishRemoval
        viewModel.onAction(FavoritesAction.Remove(newer.id))
        runCurrent()

        repository.finishRemoval = null
        viewModel.onAction(FavoritesAction.Remove(id = 3L))
        runCurrent()
        finishRemoval.complete(Unit)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.removal)
        assertEquals(listOf(older), viewModel.uiState.value.articles)
    }

    @Test
    fun `leaving Favorites dismisses the visible Undo`() = runTest {
        viewModel.onAction(FavoritesAction.Remove(newer.id))
        advanceUntilIdle()
        val removal = assertNotNull(viewModel.uiState.value.removal)

        viewModel.onAction(FavoritesAction.Leave)
        viewModel.onAction(FavoritesAction.UndoOfferEnded(removal = removal, undoRequested = true))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.removal)
        assertEquals(listOf(older), viewModel.uiState.value.articles)
    }

    @Test
    fun `leaving before publication suppresses Undo`() = runTest {
        val backgroundWrites = CoroutineScope(
            backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler),
        )
        val favoritesViewModel = FavoritesViewModel(
            repository = repository,
            applicationScope = backgroundWrites,
        )
        val finishRemoval = CompletableDeferred<Unit>()
        repository.finishRemoval = finishRemoval
        favoritesViewModel.onAction(FavoritesAction.Remove(newer.id))
        finishRemoval.complete(Unit)

        assertEquals(listOf(older), repository.getFavoritesFlow().first())
        assertNull(favoritesViewModel.uiState.value.removal)
        favoritesViewModel.onAction(FavoritesAction.Leave)
        runCurrent()

        assertNull(favoritesViewModel.uiState.value.removal)
    }

    @Test
    fun `Undo follows the latest removal tap`() = runTest {
        val finishFirstRemoval = CompletableDeferred<Unit>()
        repository.finishRemoval = finishFirstRemoval
        viewModel.onAction(FavoritesAction.Remove(newer.id))
        runCurrent()

        repository.finishRemoval = null
        viewModel.onAction(FavoritesAction.Remove(older.id))
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.removal)

        finishFirstRemoval.complete(Unit)
        advanceUntilIdle()
        val latest = assertNotNull(viewModel.uiState.value.removal)

        viewModel.onAction(FavoritesAction.UndoOfferEnded(removal = latest, undoRequested = true))
        advanceUntilIdle()
        assertEquals(listOf(older), viewModel.uiState.value.articles)
    }

    @Test
    fun `pending removals finish after Favorites is cleared`() = runTest {
        val finishFirstRemoval = CompletableDeferred<Unit>()
        repository.finishRemoval = finishFirstRemoval
        viewModel.onAction(FavoritesAction.Remove(newer.id))
        runCurrent()

        repository.finishRemoval = null
        viewModel.onAction(FavoritesAction.Remove(older.id))
        viewModel.viewModelScope.cancel()
        runCurrent()
        assertEquals(listOf(newer), repository.getFavoritesFlow().first())

        finishFirstRemoval.complete(Unit)
        advanceUntilIdle()

        assertEquals(emptyList(), repository.getFavoritesFlow().first())
        assertNull(viewModel.uiState.value.removal)
    }

    @Test
    fun `Undo restores the article after Favorites is cleared`() = runTest {
        viewModel.onAction(FavoritesAction.Remove(newer.id))
        advanceUntilIdle()
        val removal = assertNotNull(viewModel.uiState.value.removal)

        val finishUndo = CompletableDeferred<Unit>()
        repository.finishUndo = finishUndo
        viewModel.onAction(FavoritesAction.UndoOfferEnded(removal = removal, undoRequested = true))
        runCurrent()
        assertEquals(listOf(older), repository.getFavoritesFlow().first())

        viewModel.viewModelScope.cancel()
        finishUndo.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(newer, older), repository.getFavoritesFlow().first())
    }
}

private class FakeFavoritesRepository(private val savedOrder: List<ArticleEntity>) :
    ArticleRepository {
    private val favorites = MutableStateFlow(savedOrder)
    val restoredIds = mutableListOf<Long>()
    var finishRemoval: CompletableDeferred<Unit>? = null
    var finishUndo: CompletableDeferred<Unit>? = null

    override fun getItemsPagination(): Pagination<ArticleEntity> {
        error("Not used")
    }

    override fun getItemFlow(id: Long): Flow<ArticleEntity?> {
        error("Not used")
    }

    override suspend fun refreshItems() {
        error("Not used")
    }

    override fun getFavoritesFlow(): Flow<List<ArticleEntity>> {
        return favorites
    }

    override suspend fun saveFavorite(article: ArticleEntity) {
        error("Not used")
    }

    override suspend fun removeFavorite(id: Long): (suspend () -> Unit)? {
        finishRemoval?.await()
        val removed = favorites.value.firstOrNull { it.id == id } ?: return null
        favorites.value -= removed
        return {
            finishUndo?.await()
            restoredIds += id
            val restored = favorites.value + removed
            favorites.value = savedOrder.filter { it in restored }
        }
    }
}
