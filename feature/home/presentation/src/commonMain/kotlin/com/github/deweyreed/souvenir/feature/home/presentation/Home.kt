@file:OptIn(ExperimentalMaterial3Api::class)

package com.github.deweyreed.souvenir.feature.home.presentation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import org.jetbrains.compose.resources.painterResource
import souvenir.feature.home.presentation.generated.resources.Res
import souvenir.feature.home.presentation.generated.resources.feature_home_favorite
import souvenir.feature.home.presentation.generated.resources.feature_home_open_in_new
import souvenir.feature.home.presentation.generated.resources.feature_home_settings

@Composable
fun Home(
    onDetailClick: (Long) -> Unit,
    onFavoritesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedContentScope: AnimatedContentScope,
    modifier: Modifier = Modifier,
) {
    val viewModel = metroViewModel<HomeViewModel>()
    SideEffect(viewModel) { viewModel.load() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HomeUi(
        uiState = uiState,
        onAction = viewModel::onAction,
        onDetailClick = onDetailClick,
        onFavoritesClick = onFavoritesClick,
        onSettingsClick = onSettingsClick,
        sharedTransitionScope = sharedTransitionScope,
        animatedContentScope = animatedContentScope,
        modifier = modifier,
    )
}

@Composable
private fun HomeUi(
    uiState: HomeUiState,
    onAction: (HomeAction) -> Unit,
    onDetailClick: (Long) -> Unit,
    onFavoritesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedContentScope: AnimatedContentScope,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            sharedTransitionScope.run {
                TopAppBar(
                    title = { Text("Spaceflight News") },
                    actions = {
                        val uriHandler = LocalUriHandler.current
                        IconButton(
                            onClick = { uriHandler.openUri("https://spaceflightnewsapi.net/") },
                        ) {
                            Icon(
                                painter = painterResource(Res.drawable.feature_home_open_in_new),
                                contentDescription = "API Documentation",
                            )
                        }
                        IconButton(onClick = onFavoritesClick) {
                            Icon(
                                painter = painterResource(Res.drawable.feature_home_favorite),
                                contentDescription = "Favorites",
                            )
                        }
                        IconButton(onClick = onSettingsClick) {
                            Icon(
                                painter = painterResource(Res.drawable.feature_home_settings),
                                contentDescription = "Settings",
                            )
                        }
                    },
                    modifier = Modifier.renderInSharedTransitionScopeOverlay(
                        zIndexInOverlay = 1f,
                    ),
                )
            }
        },
    ) { padding ->
        val items = uiState.articles
        if (uiState.isInitialContentReady && items != null) {
            val state = rememberLazyStaggeredGridState()
            LoadMoreEffect(state = state, onLoadMore = { onAction(HomeAction.LoadMoreItems) })
            ArticleList(
                items = items,
                onItemClick = onDetailClick,
                onFavoriteClick = { onAction(HomeAction.ToggleFavorite(it)) },
                sharedTransitionScope = sharedTransitionScope,
                animatedContentScope = animatedContentScope,
                modifier = Modifier.fillMaxSize(),
                state = state,
                contentPadding = padding,
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun LoadMoreEffect(
    state: LazyStaggeredGridState,
    onLoadMore: () -> Unit,
) {
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(state) {
        snapshotFlow {
            val layoutInfo = state.layoutInfo
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index
                ?: return@snapshotFlow null
            layoutInfo.totalItemsCount.takeIf { it - lastVisibleIndex <= 10 }
        }
            .distinctUntilChanged()
            .filterNotNull()
            .collect { currentOnLoadMore() }
    }
}
