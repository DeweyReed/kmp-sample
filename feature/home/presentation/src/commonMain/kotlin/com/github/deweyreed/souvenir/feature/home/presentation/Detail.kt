package com.github.deweyreed.souvenir.feature.home.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.zacsweers.metrox.viewmodel.metroViewModel
import org.jetbrains.compose.resources.painterResource
import souvenir.base.presentation.generated.resources.back
import souvenir.base.presentation.generated.resources.Res as ResBase

@Composable
fun Detail(
    id: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = metroViewModel<DetailViewModel>()
    SideEffect(viewModel, id) { viewModel.load(id) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    Content(
        uiState = uiState,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
private fun Content(
    uiState: DetailUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val article = uiState.article
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(text = article?.title ?: "")
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(ResBase.drawable.back),
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState())
                .padding(it)
                .padding(16.dp),
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalPlatformContext.current)
                    .data(article?.imageUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = article?.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = article?.summary ?: "",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
