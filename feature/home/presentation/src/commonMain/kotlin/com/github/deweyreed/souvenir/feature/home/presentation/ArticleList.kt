package com.github.deweyreed.souvenir.feature.home.presentation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.github.deweyreed.souvenir.feature.home.api.ArticleEntity
import org.jetbrains.compose.resources.painterResource
import souvenir.feature.home.presentation.generated.resources.Res
import souvenir.feature.home.presentation.generated.resources.feature_home_favorite
import souvenir.feature.home.presentation.generated.resources.feature_home_favorite_border

@Composable
internal fun ArticleList(
    items: List<ArticleEntity>,
    onItemClick: (Long) -> Unit,
    onFavoriteClick: (ArticleEntity) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedContentScope: AnimatedContentScope,
    modifier: Modifier = Modifier,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    contentPadding: PaddingValues = PaddingValues.Zero,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(240.dp),
        modifier = modifier,
        state = state,
        contentPadding = contentPadding + PaddingValues(16.dp),
        verticalItemSpacing = 16.dp,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items = items, key = { it.id }) { item ->
            CardContent(
                article = item,
                onClick = { onItemClick(item.id) },
                onFavoriteClick = { onFavoriteClick(item) },
                sharedTransitionScope = sharedTransitionScope,
                animatedContentScope = animatedContentScope,
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun CardContent(
    article: ArticleEntity,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedContentScope: AnimatedContentScope,
    modifier: Modifier = Modifier,
) {
    Card(onClick = onClick, modifier = modifier) {
        sharedTransitionScope.run {
            AsyncImage(
                model = ImageRequest.Builder(LocalPlatformContext.current)
                    .data(article.imageUrl)
                    .crossfade(true)
                    .placeholderMemoryCacheKey(article.imageUrl)
                    .memoryCacheKey(article.imageUrl)
                    .build(),
                contentDescription = article.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .sharedElement(
                        sharedContentState = rememberSharedContentState(article.id),
                        animatedVisibilityScope = animatedContentScope,
                    )
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(CardDefaults.shape),
            )
        }
        Column(modifier = Modifier.padding(16.dp)) {
            Row {
                Text(
                    text = article.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                IconButton(onClick = onFavoriteClick) {
                    Icon(
                        painter = painterResource(
                            if (article.isFavorite) {
                                Res.drawable.feature_home_favorite
                            } else {
                                Res.drawable.feature_home_favorite_border
                            },
                        ),
                        contentDescription = if (article.isFavorite) {
                            "Remove from favorites"
                        } else {
                            "Save to favorites"
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = article.summary.trim(),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
