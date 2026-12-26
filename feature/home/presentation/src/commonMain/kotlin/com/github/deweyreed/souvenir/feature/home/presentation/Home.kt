package com.github.deweyreed.souvenir.feature.home.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import souvenir.feature.home.presentation.generated.resources.Res
import souvenir.feature.home.presentation.generated.resources.feature_home_open_in_new
import souvenir.feature.home.presentation.generated.resources.feature_home_settings

@Composable
fun Home(
    onDetailClick: (Long) -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = metroViewModel<HomeViewModel>()
    SideEffect(viewModel) { viewModel.load() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favorites = metroViewModel<FavoritesViewModel>()
    LifecycleResumeEffect(favorites) {
        onPauseOrDispose { favorites.onAction(FavoritesAction.Leave) }
    }
    val favoritesState by favorites.uiState.collectAsStateWithLifecycle()
    Content(
        uiState = uiState,
        onAction = viewModel::onAction,
        favoritesState = favoritesState,
        onLoadFavorites = favorites::load,
        onFavoritesAction = favorites::onAction,
        onDetailClick = onDetailClick,
        onSettingsClick = onSettingsClick,
        modifier = modifier,
    )
}

@Composable
private fun Content(
    uiState: HomeUiState,
    onAction: (HomeAction) -> Unit,
    favoritesState: FavoritesUiState,
    onLoadFavorites: () -> Unit,
    onFavoritesAction: (FavoritesAction) -> Unit,
    onDetailClick: (Long) -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pager = rememberPagerState { HomeTab.entries.size }
    val latestGrid = rememberLazyStaggeredGridState()
    val favoritesGrid = rememberLazyStaggeredGridState()
    val inFavorites = pager.settledPage == HomeTab.Favorites.ordinal
    if (inFavorites) {
        DisposableEffect(Unit) {
            onLoadFavorites()
            onDispose { onFavoritesAction(FavoritesAction.Leave) }
        }
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                TopBar(onSettingsClick = onSettingsClick)
                Tabs(pager)
            }
        },
        snackbarHost = {
            if (inFavorites) {
                FavoritesSnackbarHost(
                    removal = favoritesState.removal,
                    onAction = onFavoritesAction,
                )
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { page ->
            when (HomeTab.entries[page]) {
                HomeTab.Latest -> {
                    LatestContent(
                        uiState = uiState,
                        onAction = onAction,
                        onDetailClick = onDetailClick,
                        active = !inFavorites,
                        modifier = Modifier.fillMaxSize(),
                        state = latestGrid,
                    )
                }
                HomeTab.Favorites -> {
                    FavoritesContent(
                        uiState = favoritesState,
                        onAction = onFavoritesAction,
                        onDetailClick = onDetailClick,
                        modifier = Modifier.fillMaxSize(),
                        state = favoritesGrid,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        title = { Text("Spaceflight News") },
        modifier = modifier,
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
            IconButton(onClick = onSettingsClick) {
                Icon(
                    painter = painterResource(Res.drawable.feature_home_settings),
                    contentDescription = "Settings",
                )
            }
        },
    )
}

private enum class HomeTab(val title: String) {
    Latest("Latest"),
    Favorites("Favorites"),
}

@Composable
private fun Tabs(
    pager: PagerState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    PrimaryTabRow(selectedTabIndex = pager.currentPage, modifier = modifier) {
        HomeTab.entries.forEachIndexed { index, tab ->
            Tab(
                selected = pager.currentPage == index,
                onClick = {
                    if (pager.targetPage != index) {
                        scope.launch { pager.animateScrollToPage(index) }
                    }
                },
                text = { Text(tab.title) },
            )
        }
    }
}

@Composable
private fun LatestContent(
    uiState: HomeUiState,
    onAction: (HomeAction) -> Unit,
    onDetailClick: (Long) -> Unit,
    active: Boolean,
    modifier: Modifier = Modifier,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
) {
    val items = uiState.articles
    if (uiState.isInitialContentReady && items != null) {
        if (active) {
            LoadMoreEffect(state = state, onLoadMore = { onAction(HomeAction.LoadMoreItems) })
        }
        ArticleList(
            items = items,
            onItemClick = onDetailClick,
            onFavoriteClick = { onAction(HomeAction.ToggleFavorite(it)) },
            modifier = modifier,
            state = state,
        )
    } else {
        Box(modifier = modifier) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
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

@Composable
private fun FavoritesContent(
    uiState: FavoritesUiState,
    onAction: (FavoritesAction) -> Unit,
    onDetailClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
) {
    val articles = uiState.articles ?: return
    if (articles.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("No favorites yet")
        }
    } else {
        ArticleList(
            items = articles,
            onItemClick = onDetailClick,
            onFavoriteClick = { onAction(FavoritesAction.Remove(it.id)) },
            modifier = modifier,
            state = state,
        )
    }
}

@Composable
private fun FavoritesSnackbarHost(
    removal: FavoritesUiState.FavoriteRemoval?,
    onAction: (FavoritesAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hostState = remember { SnackbarHostState() }
    SnackbarHost(hostState = hostState, modifier = modifier)

    if (removal == null) return

    val currentOnAction by rememberUpdatedState(onAction)
    LaunchedEffect(removal) {
        val result = hostState.showSnackbar(
            message = "Removed from favorites",
            actionLabel = "Undo",
            duration = SnackbarDuration.Short,
        )
        currentOnAction(
            FavoritesAction.UndoOfferEnded(
                removal = removal,
                undoRequested = result == SnackbarResult.ActionPerformed,
            ),
        )
    }
}
