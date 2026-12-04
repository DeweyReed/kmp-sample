package com.github.deweyreed.souvenir.feature.home.api

data class ArticleEntity(
    val id: Long,
    val title: String,
    val imageUrl: String,
    val summary: String,
    val url: String,
    val publishedAt: String,
    val updatedAt: String,
    val isFavorite: Boolean,
)
