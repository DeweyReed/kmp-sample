@file:OptIn(ExperimentalMaterial3Api::class)

package com.github.deweyreed.souvenir.feature.home.presentation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import org.jetbrains.compose.resources.painterResource
import souvenir.base.presentation.generated.resources.Res
import souvenir.base.presentation.generated.resources.back

@Composable
fun Favorites(
    onDetailClick: (Long) -> Unit,
    onBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedContentScope: AnimatedContentScope,
    modifier: Modifier = Modifier,
) {
    val viewModel = metroViewModel<FavoritesViewModel>()
    SideEffect(viewModel) { viewModel.load() }
    LifecycleResumeEffect(viewModel) {
        onPauseOrDispose { viewModel.onAction(FavoritesAction.Leave) }
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    Content(
        uiState = uiState,
        onAction = viewModel::onAction,
        onDetailClick = onDetailClick,
        onBack = onBack,
        sharedTransitionScope = sharedTransitionScope,
        animatedContentScope = animatedContentScope,
        modifier = modifier,
    )
}

@Composable
private fun Content(
    uiState: FavoritesUiState,
    onAction: (FavoritesAction) -> Unit,
    onDetailClick: (Long) -> Unit,
    onBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedContentScope: AnimatedContentScope,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Favorites") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(Res.drawable.back),
                            contentDescription = "Back"
                        )
                    }
                },
            )
        },
        snackbarHost = {
            val hostState = remember { SnackbarHostState() }
            val removal = uiState.removal
            if (removal != null) {
                LaunchedEffect(removal) {
                    val result = hostState.showSnackbar(
                        message = "Removed from favorites",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    onAction(
                        FavoritesAction.UndoOfferEnded(
                            removal = removal,
                            undoRequested = result == SnackbarResult.ActionPerformed,
                        ),
                    )
                }
            }
            SnackbarHost(hostState = hostState)
        },
    ) { padding ->
        val articles = uiState.articles ?: return@Scaffold
        if (articles.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("No favorites yet")
            }
        } else {
            ArticleList(
                items = articles,
                onItemClick = onDetailClick,
                onFavoriteClick = { onAction(FavoritesAction.Remove(it.id)) },
                sharedTransitionScope = sharedTransitionScope,
                animatedContentScope = animatedContentScope,
                modifier = Modifier.fillMaxSize(),
                contentPadding = padding,
            )
        }
    }
}
