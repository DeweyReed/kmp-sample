package com.github.deweyreed.souvenir.feature.home.data

import com.github.deweyreed.souvenir.feature.home.api.ArticleEntity
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Instant

class ArticleRepositoryImplTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dao = FakeArticleDao()
    private val requests = mutableListOf<String>()
    private var respondToRequest: MockRequestHandler = { fail("Unexpected request: ${it.url}") }
    private val client = HttpClient(MockEngine) {
        engine {
            dispatcher = testDispatcher
            addHandler { request ->
                requests += request.url.toString()
                respondToRequest(request)
            }
        }
        defaultRequest { url("$API/") }
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }
    private val repository = ArticleRepositoryImpl(ioDispatcher = testDispatcher, dao = dao, httpClient = client)

    @AfterTest
    fun closeClient() {
        client.close()
    }

    @Test
    fun `favorites survive feed replacement`() = runTest(testDispatcher) {
        val older = article(1L)
        val newer = article(2L)
        val first = article(4L)
        val second = article(3L)
        dao.feed.value = listOf(older, newer)
        dao.insertFavorite(older.toFavoriteArticleData(saveOrder = 0L))
        dao.insertFavorite(newer.toFavoriteArticleData(saveOrder = 0L))
        dao.nextPage = "$FIRST_PAGE?offset=99"
        respondToRequest = { respondWithPage(first, second, nextPage = NEXT_PAGE) }

        repository.refreshItems()

        assertEquals(listOf(FIRST_PAGE), requests)
        assertEquals(
            listOf(first, second).map { it.toEntity(isFavorite = false) },
            repository.getItemsPagination().flow.first(),
        )
        assertEquals(NEXT_PAGE, dao.nextPage)
        assertEquals(
            listOf(newer, older).map { it.toEntity(isFavorite = true) },
            repository.getFavoritesFlow().first(),
        )
        assertEquals(older.toEntity(isFavorite = true), repository.getItemFlow(older.id).first())
    }

    @Test
    fun `pages update saved fields without moving favorites`() = runTest(testDispatcher) {
        val original = article(1L)
        val untouched = article(2L)
        val refreshed = article(id = original.id, edition = 2)
        val paged = article(id = original.id, edition = 3)
        val retained = article(3L)
        val appended = article(4L)
        dao.feed.value = listOf(original, untouched)
        dao.insertFavorite(original.toFavoriteArticleData(saveOrder = 0L))
        dao.insertFavorite(untouched.toFavoriteArticleData(saveOrder = 0L))
        val pagination = repository.getItemsPagination()
        val favorites = repository.getFavoritesFlow()

        respondToRequest = { respondWithPage(refreshed, retained, nextPage = NEXT_PAGE) }
        repository.refreshItems()
        assertEquals(listOf(untouched, refreshed).map { it.toEntity(isFavorite = true) }, favorites.first())

        respondToRequest = { respondWithPage(paged, appended) }
        pagination.loadMore()
        assertEquals(listOf(untouched, paged).map { it.toEntity(isFavorite = true) }, favorites.first())
        assertEquals(
            listOf(retained.title to false, paged.title to true, appended.title to false),
            pagination.flow.first().map { it.title to it.isFavorite },
        )
        assertEquals(listOf(FIRST_PAGE, NEXT_PAGE), requests)
        assertNull(dao.nextPage)
    }

    @Test
    fun `refresh keeps articles with unreadable timestamps`() = runTest(testDispatcher) {
        val published = article(1L).copy(
            publishedAt = "2026-01-01T05:30:00.123456789+05:30",
            updatedAt = "unknown",
        )
        val updated = article(2L).copy(
            publishedAt = "unknown",
            updatedAt = "2026-02-01T00:00:00.456-04:00",
        )
        respondToRequest = { respondWithPage(published, updated) }

        repository.refreshItems()

        val articles = repository.getItemsPagination().flow.first()
        assertEquals(listOf(published.id, updated.id), articles.map { it.id })
        val (publishedCard, updatedCard) = articles
        assertEquals(Instant.parse("2026-01-01T00:00:00.123456789Z"), publishedCard.publishedAt)
        assertNull(publishedCard.updatedAt)
        assertNull(updatedCard.publishedAt)
        assertEquals(Instant.parse("2026-02-01T04:00:00.456Z"), updatedCard.updatedAt)
        assertEquals(publishedCard, repository.getItemFlow(published.id).first())
        assertEquals(updatedCard, repository.getItemFlow(updated.id).first())
    }

    @Test
    fun `saving a card uses current fields or its snapshot`() = runTest(testDispatcher) {
        val evicted = article(1L).copy(
            publishedAt = "2026-01-01",
            updatedAt = "2026-02-01T01:00:00.123+01:00",
        )
        val stale = article(2L)
        val latest = article(id = stale.id, edition = 2)
        dao.feed.value = listOf(evicted, stale)
        val feed = repository.getItemsPagination().flow
        val (evictedCard, staleCard) = feed.first()
        respondToRequest = { respondWithPage(latest) }
        repository.refreshItems()
        val latestCard = feed.first().single()

        repository.saveFavorite(evictedCard)
        repository.saveFavorite(staleCard)

        val favorites = repository.getFavoritesFlow().first()
        assertEquals(
            listOf(latestCard.copy(isFavorite = true), evictedCard.copy(isFavorite = true)),
            favorites,
        )
        val (currentFavorite, evictedFavorite) = favorites
        assertEquals(Instant.parse(latest.publishedAt), currentFavorite.publishedAt)
        assertEquals(Instant.parse(latest.updatedAt), currentFavorite.updatedAt)
        assertNull(evictedFavorite.publishedAt)
        val expectedUpdate = "2026-02-01T00:00:00.123Z"
        assertEquals(Instant.parse(expectedUpdate), evictedFavorite.updatedAt)
        val savedSnapshot = assertNotNull(dao.getFavoriteFlow(evicted.id).first())
        assertEquals("", savedSnapshot.publishedAt)
        assertEquals(expectedUpdate, savedSnapshot.updatedAt)
        assertEquals(evictedFavorite, repository.getItemFlow(evicted.id).first())
    }

    @Test
    fun `failed requests preserve cached data`() = runTest(testDispatcher) {
        val cached = article(1L)
        dao.feed.value = listOf(cached)
        dao.insertFavorite(cached.toFavoriteArticleData(saveOrder = 0L))
        dao.nextPage = NEXT_PAGE
        respondToRequest = { respondError(HttpStatusCode.InternalServerError) }
        val pagination = repository.getItemsPagination()
        val expected = listOf(cached.toEntity(isFavorite = true))

        repository.refreshItems()

        assertEquals(expected, pagination.flow.first())
        assertEquals(NEXT_PAGE, dao.nextPage)
        assertEquals(expected, repository.getFavoritesFlow().first())

        pagination.loadMore()

        assertEquals(expected, pagination.flow.first())
        assertEquals(NEXT_PAGE, dao.nextPage)
        assertEquals(expected, repository.getFavoritesFlow().first())
        assertEquals(listOf(FIRST_PAGE, NEXT_PAGE), requests)
    }

    @Test
    fun `load more does nothing without a next page`() = runTest(testDispatcher) {
        val cached = article(1L)
        dao.feed.value = listOf(cached)
        val pagination = repository.getItemsPagination()

        pagination.loadMore()

        assertTrue(requests.isEmpty())
        assertEquals(listOf(cached.toEntity(isFavorite = false)), pagination.flow.first())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `load more ignores a call while another is in flight`() = runTest(testDispatcher) {
        val paged = article(2L)
        val requestStarted = CompletableDeferred<Unit>()
        val finishRequest = CompletableDeferred<Unit>()
        dao.nextPage = NEXT_PAGE
        respondToRequest = {
            requestStarted.complete(Unit)
            finishRequest.await()
            respondWithPage(paged)
        }
        val pagination = repository.getItemsPagination()
        val inFlight = launch { pagination.loadMore() }

        requestStarted.await()
        val second = launch { pagination.loadMore() }
        runCurrent()
        assertTrue(second.isCompleted, "The second call should finish while the first is in flight")
        assertEquals(listOf(NEXT_PAGE), requests)
        assertEquals(emptyList(), pagination.flow.first())
        assertEquals(NEXT_PAGE, dao.nextPage)

        finishRequest.complete(Unit)
        inFlight.join()
        assertEquals(listOf(NEXT_PAGE), requests)
        assertEquals(listOf(paged.toEntity(isFavorite = false)), pagination.flow.first())
        assertNull(dao.nextPage)
    }

    @Test
    fun `load more works again after cancellation`() = runTest(testDispatcher) {
        val paged = article(2L)
        val requestStarted = CompletableDeferred<Unit>()
        dao.nextPage = NEXT_PAGE
        respondToRequest = {
            requestStarted.complete(Unit)
            awaitCancellation()
        }
        val pagination = repository.getItemsPagination()
        val inFlight = launch { pagination.loadMore() }
        requestStarted.await()
        inFlight.cancelAndJoin()

        assertEquals(emptyList(), pagination.flow.first())
        assertEquals(NEXT_PAGE, dao.nextPage)

        respondToRequest = { respondWithPage(paged) }
        pagination.loadMore()

        assertEquals(listOf(NEXT_PAGE, NEXT_PAGE), requests)
        assertEquals(listOf(paged.toEntity(isFavorite = false)), pagination.flow.first())
        assertNull(dao.nextPage)
    }

    @Test
    fun `Home reflects favorite changes`() = runTest(testDispatcher) {
        val cached = article(1L)
        dao.feed.value = listOf(cached)
        val updates = repository.getItemsPagination().flow.map { it.single() }.produceIn(backgroundScope)
        val card = ArticleEntity(
            id = cached.id,
            title = cached.title,
            imageUrl = cached.imageUrl,
            summary = cached.summary,
            url = cached.url,
            publishedAt = Instant.parse(cached.publishedAt),
            updatedAt = Instant.parse(cached.updatedAt),
            isFavorite = false,
        )
        val favorite = card.copy(isFavorite = true)

        assertEquals(card, updates.receive())
        repository.saveFavorite(card)
        assertEquals(favorite, updates.receive())
        repository.saveFavorite(card)
        val undo = assertNotNull(repository.removeFavorite(card.id))
        assertEquals(card, updates.receive())
        undo()
        assertEquals(favorite, updates.receive())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Home preserves order and skips identical lists`() = runTest(testDispatcher) {
        val favoriteIds = MutableStateFlow(emptyList<Long>())
        dao.favoriteIds = favoriteIds
        dao.feed.value = listOf(article(2L), article(1L))
        val updates = repository.getItemsPagination().flow
            .map { articles -> articles.map { it.id to it.isFavorite } }
            .produceIn(backgroundScope)

        assertEquals(listOf(2L to false, 1L to false), updates.receive())
        favoriteIds.value = listOf(1L, 2L)
        assertEquals(listOf(2L to true, 1L to true), updates.receive())
        favoriteIds.value = listOf(2L, 1L)
        runCurrent()
        favoriteIds.value = listOf(2L, 1L, 99L)
        runCurrent()
        assertTrue(updates.tryReceive().isFailure)

        favoriteIds.value = listOf(2L, 99L)
        assertEquals(listOf(2L to true, 1L to false), updates.receive())
    }

    @Test
    fun `Favorites skips identical lists`() = runTest(testDispatcher) {
        val original = article(1L).toFavoriteArticleData(saveOrder = 1L)
        val updated = original.copy(title = "Updated article")
        dao.favoriteLists = flowOf(listOf(original), listOf(original), listOf(updated))

        val titles = repository.getFavoritesFlow().map { it.single().title }.toList()

        assertEquals(listOf(original.title, updated.title), titles)
    }

    @Test
    fun `detail switches between Home and the saved copy`() = runTest(testDispatcher) {
        val saved = article(1L)
        val home = article(id = saved.id, edition = 2)
        dao.insertFavorite(saved.toFavoriteArticleData(saveOrder = 0L))
        val updates = repository.getItemFlow(saved.id).produceIn(backgroundScope)
        val savedDetail = saved.toEntity(isFavorite = true)
        val homeDetail = home.toEntity(isFavorite = true)

        assertEquals(savedDetail, updates.receive())
        dao.feed.value = listOf(home)
        assertEquals(homeDetail, updates.receive())
        dao.feed.value = emptyList()
        assertEquals(savedDetail, updates.receive())
        val undo = assertNotNull(repository.removeFavorite(saved.id))
        assertNull(updates.receive())
        undo()
        assertEquals(savedDetail, updates.receive())
        dao.feed.value = listOf(home)
        assertEquals(homeDetail, updates.receive())
        repository.removeFavorite(saved.id)
        assertEquals(homeDetail.copy(isFavorite = false), updates.receive())
        dao.feed.value = emptyList()
        assertNull(updates.receive())
    }

    @Test
    fun `Undo restores the offline favorite and its position`() = runTest(testDispatcher) {
        val middle = article(2L).copy(updatedAt = "unknown")
        val saved = listOf(article(1L), middle, article(3L))
        saved.forEach { dao.insertFavorite(it.toFavoriteArticleData(saveOrder = 0L)) }
        val updates = repository.getFavoritesFlow().produceIn(backgroundScope)
        val expected = saved.asReversed().map { it.toEntity(isFavorite = true) }

        assertEquals(expected, updates.receive())
        val undo = assertNotNull(repository.removeFavorite(middle.id))
        assertEquals(expected.filterNot { it.id == middle.id }, updates.receive())
        assertNull(repository.removeFavorite(middle.id))
        undo()
        val restored = updates.receive()
        assertEquals(expected, restored)
        val restoredMiddle = restored[1]
        assertEquals(Instant.parse(middle.publishedAt), restoredMiddle.publishedAt)
        assertNull(restoredMiddle.updatedAt)
        assertEquals(restoredMiddle, repository.getItemFlow(middle.id).first())
    }

    @Test
    fun `Undo uses current fields and keeps an existing save`() = runTest(testDispatcher) {
        val original = article(1L)
        val current = article(id = original.id, edition = 2)
        val other = article(2L)
        dao.feed.value = listOf(original)
        repository.saveFavorite(original.toEntity(isFavorite = false))
        val undo = assertNotNull(repository.removeFavorite(original.id))
        val favorites = repository.getFavoritesFlow()

        dao.feed.value = listOf(current, other)
        undo()
        val currentFavorite = current.toEntity(isFavorite = true)
        assertEquals(listOf(currentFavorite), favorites.first())

        val staleUndo = assertNotNull(repository.removeFavorite(original.id))
        repository.saveFavorite(other.toEntity(isFavorite = false))
        val card = current.toEntity(isFavorite = false)
        repository.saveFavorite(card)
        repository.saveFavorite(card)
        staleUndo()

        assertEquals(listOf(currentFavorite, other.toEntity(isFavorite = true)), favorites.first())
    }

    private fun article(id: Long, edition: Int = 1): ArticleData {
        return ArticleData(
            id = id,
            title = "Article $id edition $edition",
            url = "https://example.com/articles/$id/$edition",
            imageUrl = "https://example.com/images/$id/$edition.jpg",
            summary = "Summary $id edition $edition",
            publishedAt = "2026-01-0${edition}T00:00:00Z",
            updatedAt = "2026-02-0${edition}T00:00:00Z",
        )
    }

    private fun MockRequestHandleScope.respondWithPage(
        vararg articles: ArticleData,
        nextPage: String? = null,
    ): HttpResponseData {
        val results = articles.joinToString(separator = ",") { article ->
            """
            {
                "id": ${article.id},
                "title": "${article.title}",
                "authors": [],
                "url": "${article.url}",
                "image_url": "${article.imageUrl}",
                "news_site": "Example",
                "summary": "${article.summary}",
                "published_at": "${article.publishedAt}",
                "updated_at": "${article.updatedAt}",
                "featured": false
            }
            """.trimIndent()
        }
        val next = nextPage?.let { "\"$it\"" } ?: "null"
        return respond(
            content = """{"count": ${articles.size}, "next": $next, "results": [$results]}""",
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
    }
}

private class FakeArticleDao : ArticleDao {
    val feed = MutableStateFlow<List<ArticleData>>(emptyList())
    private val saved = MutableStateFlow<List<FavoriteArticleData>>(emptyList())
    var nextPage: String? = null
    var favoriteIds: Flow<List<Long>> = saved.map { favorites -> favorites.map { it.id } }
    var favoriteLists: Flow<List<FavoriteArticleData>> = saved.map { favorites ->
        favorites.sortedByDescending { it.saveOrder }
    }
    private var nextSaveOrder = 1L

    override fun getItemsFlow(): Flow<List<ArticleData>> {
        return feed
    }

    override suspend fun getItemCount(): Int {
        return feed.value.size
    }

    override fun getItemFlow(id: Long): Flow<ArticleData?> {
        return feed.map { articles -> articles.firstOrNull { it.id == id } }
    }

    override suspend fun getNextPage(): String? {
        return nextPage
    }

    override suspend fun insertItems(items: List<ArticleData>) {
        feed.value += items
    }

    override suspend fun deleteItemById(id: Long) {
        feed.value = feed.value.filterNot { it.id == id }
    }

    override suspend fun clearItems() {
        feed.value = emptyList()
    }

    override suspend fun upsertPagingState(pagingState: ArticlePagingStateData) {
        nextPage = pagingState.nextPage
    }

    override fun getFavoriteIdsFlow(): Flow<List<Long>> {
        return favoriteIds
    }

    override fun getFavoritesFlow(): Flow<List<FavoriteArticleData>> {
        return favoriteLists
    }

    override fun getFavoriteFlow(id: Long): Flow<FavoriteArticleData?> {
        return saved.map { favorites -> favorites.firstOrNull { it.id == id } }
    }

    override suspend fun insertFavorite(article: FavoriteArticleData) {
        if (saved.value.any { it.id == article.id }) return
        saved.value += if (article.saveOrder == 0L) {
            article.copy(saveOrder = nextSaveOrder++)
        } else {
            article
        }
    }

    override suspend fun deleteFavorite(id: Long) {
        saved.value = saved.value.filterNot { it.id == id }
    }

    override suspend fun updateFavorite(
        id: Long,
        title: String,
        url: String,
        imageUrl: String,
        summary: String,
        publishedAt: String,
        updatedAt: String,
    ) {
        saved.value = saved.value.map { article ->
            if (article.id == id) {
                article.copy(
                    title = title,
                    url = url,
                    imageUrl = imageUrl,
                    summary = summary,
                    publishedAt = publishedAt,
                    updatedAt = updatedAt,
                )
            } else {
                article
            }
        }
    }
}

private const val API = "https://api.test/v4"
private const val FIRST_PAGE = "$API/articles"
private const val NEXT_PAGE = "$FIRST_PAGE?offset=1"
