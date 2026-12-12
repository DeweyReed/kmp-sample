package com.github.deweyreed.souvenir.feature.home.api

import kotlin.time.Instant

data class ArticleEntity(
    val id: Long,
    val title: String,
    val imageUrl: String,
    val summary: String,
    val url: String,
    val publishedAt: Instant?,
    val updatedAt: Instant?,
    val isFavorite: Boolean,
)
