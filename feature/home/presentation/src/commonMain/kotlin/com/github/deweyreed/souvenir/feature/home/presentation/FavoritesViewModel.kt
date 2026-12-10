package com.github.deweyreed.souvenir.feature.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.deweyreed.souvenir.base.api.Qualifiers
import com.github.deweyreed.souvenir.feature.home.api.ArticleEntity
import com.github.deweyreed.souvenir.feature.home.api.ArticleRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class FavoritesUiState(
    val articles: List<ArticleEntity>? = null,
    val removal: FavoriteRemoval? = null,
) {
    class FavoriteRemoval(val undo: suspend () -> Unit)
}

internal sealed interface FavoritesAction {
    data class Remove(val id: Long) : FavoritesAction
    data class UndoOfferEnded(
        val removal: FavoritesUiState.FavoriteRemoval,
        val undoRequested: Boolean,
    ) : FavoritesAction

    data object Leave : FavoritesAction
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
internal class FavoritesViewModel(
    private val repository: ArticleRepository,
    @Qualifiers.CoroutineScope.Application private val applicationScope: CoroutineScope,
) : ViewModel() {
    val uiState: StateFlow<FavoritesUiState>
        field = MutableStateFlow(FavoritesUiState())
    private var loadJob: Job? = null
    private var removalVersion = 0L

    fun load() {
        if (loadJob != null) return
        loadJob = viewModelScope.launch {
            repository.getFavoritesFlow().collect { articles ->
                uiState.update { it.copy(articles = articles) }
            }
        }
    }

    fun onAction(action: FavoritesAction) {
        when (action) {
            is FavoritesAction.Remove -> remove(action.id)
            is FavoritesAction.UndoOfferEnded -> {
                if (uiState.value.removal !== action.removal) return
                uiState.update { it.copy(removal = null) }
                if (action.undoRequested) {
                    applicationScope.launch { action.removal.undo() }
                }
            }
            FavoritesAction.Leave -> {
                ++removalVersion
                uiState.update { it.copy(removal = null) }
            }
        }
    }

    private fun remove(id: Long) {
        val version = ++removalVersion
        uiState.update { it.copy(removal = null) }
        applicationScope.launch {
            val undo = repository.removeFavorite(id) ?: return@launch
            viewModelScope.launch {
                if (version == removalVersion) {
                    uiState.update { it.copy(removal = FavoritesUiState.FavoriteRemoval(undo)) }
                }
            }
        }
    }
}
