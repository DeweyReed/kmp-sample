package com.github.deweyreed.souvenir.feature.home.data

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

@Dao
interface ArticleDao {
    // region Home

    @Query("SELECT * FROM Article ORDER BY database_id")
    fun getItemsFlow(): Flow<List<ArticleData>>

    @Query("SELECT COUNT(*) FROM Article")
    suspend fun getItemCount(): Int

    @Query("SELECT * FROM Article WHERE id = :id LIMIT 1")
    fun getItemFlow(id: Long): Flow<ArticleData?>

    @Query("SELECT next_page FROM ArticlePagingState WHERE id = 0")
    suspend fun getNextPage(): String?

    @Upsert
    suspend fun insertItems(items: List<ArticleData>)

    @Query("DELETE FROM Article WHERE id = :id")
    suspend fun deleteItemById(id: Long)

    @Query("DELETE FROM Article")
    suspend fun clearItems()

    @Upsert
    suspend fun upsertPagingState(pagingState: ArticlePagingStateData)

    @Transaction
    suspend fun replacePage(items: List<ArticleData>, nextPage: String?) {
        clearItems()
        writePage(items = items, nextPage = nextPage)
    }

    @Transaction
    suspend fun appendPage(items: List<ArticleData>, nextPage: String?) {
        items.forEach { deleteItemById(it.id) }
        writePage(items = items, nextPage = nextPage)
    }

    private suspend fun writePage(items: List<ArticleData>, nextPage: String?) {
        insertItems(items)
        items.forEach { article ->
            updateFavorite(
                id = article.id,
                title = article.title,
                url = article.url,
                imageUrl = article.imageUrl,
                summary = article.summary,
                publishedAt = article.publishedAt,
                updatedAt = article.updatedAt,
            )
        }
        upsertPagingState(ArticlePagingStateData(nextPage = nextPage))
    }

    // endregion Home

    // region Favorites

    @Query("SELECT id FROM FavoriteArticle")
    fun getFavoriteIdsFlow(): Flow<List<Long>>

    @Query("SELECT * FROM FavoriteArticle ORDER BY save_order DESC")
    fun getFavoritesFlow(): Flow<List<FavoriteArticleData>>

    @Query("SELECT * FROM FavoriteArticle WHERE id = :id")
    fun getFavoriteFlow(id: Long): Flow<FavoriteArticleData?>

    @Upsert
    suspend fun insertFavorite(article: FavoriteArticleData)

    @Query("DELETE FROM FavoriteArticle WHERE id = :id")
    suspend fun deleteFavorite(id: Long)

    @Query(
        """
        UPDATE FavoriteArticle
        SET title = :title, url = :url, image_url = :imageUrl, summary = :summary,
            published_at = :publishedAt, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateFavorite(
        id: Long,
        title: String,
        url: String,
        imageUrl: String,
        summary: String,
        publishedAt: String,
        updatedAt: String,
    )

    @Transaction
    suspend fun saveFavorite(article: ArticleData, saveOrder: Long = 0L) {
        if (getFavoriteFlow(article.id).first() != null) return
        val current = getItemFlow(article.id).first() ?: article
        insertFavorite(current.toFavoriteArticleData(saveOrder = saveOrder))
    }

    @Transaction
    suspend fun removeFavorite(id: Long): FavoriteArticleData? {
        val favorite = getFavoriteFlow(id).first() ?: return null
        deleteFavorite(id)
        return favorite
    }

    // endregion Favorites
}
