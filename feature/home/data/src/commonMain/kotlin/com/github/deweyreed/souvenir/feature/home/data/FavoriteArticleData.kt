package com.github.deweyreed.souvenir.feature.home.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.github.deweyreed.souvenir.feature.home.api.ArticleEntity
import kotlin.time.Instant

@Entity(
    tableName = "FavoriteArticle",
    indices = [Index(value = ["id"], unique = true)],
)
data class FavoriteArticleData(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "save_order")
    val saveOrder: Long = 0L,
    @ColumnInfo(name = "id")
    val id: Long,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "url")
    val url: String,
    @ColumnInfo(name = "image_url")
    val imageUrl: String,
    @ColumnInfo(name = "summary")
    val summary: String,
    @ColumnInfo(name = "published_at")
    val publishedAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
)

internal fun ArticleData.toFavoriteArticleData(saveOrder: Long): FavoriteArticleData {
    return FavoriteArticleData(
        saveOrder = saveOrder,
        id = id,
        title = title,
        url = url,
        imageUrl = imageUrl,
        summary = summary,
        publishedAt = publishedAt,
        updatedAt = updatedAt,
    )
}

internal fun FavoriteArticleData.toData(): ArticleData {
    return ArticleData(
        id = id,
        title = title,
        url = url,
        imageUrl = imageUrl,
        summary = summary,
        publishedAt = publishedAt,
        updatedAt = updatedAt,
    )
}

internal fun FavoriteArticleData.toEntity(): ArticleEntity {
    return ArticleEntity(
        id = id,
        title = title,
        imageUrl = imageUrl,
        summary = summary,
        url = url,
        publishedAt = Instant.parseOrNull(publishedAt),
        updatedAt = Instant.parseOrNull(updatedAt),
        isFavorite = true,
    )
}
