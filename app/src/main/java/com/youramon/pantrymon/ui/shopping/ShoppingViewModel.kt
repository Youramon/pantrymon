package com.youramon.pantrymon.ui.shopping

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.ai.AiError
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.model.ShoppingItemDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ShoppingUiState(
    val items: List<ShoppingItem> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
    val errorRes: Int? = null,
    val movedCountEvent: Int? = null
) {
    val uncheckedByCategory: Map<PantryCategory, List<ShoppingItem>>
        get() = items
            .filterNot { it.checked }
            .sortedBy(ShoppingItem::name)
            .groupBy { it.category }

    val checkedItems: List<ShoppingItem>
        get() = items.filter { it.checked }.sortedBy(ShoppingItem::name)

    val checkedCount: Int
        get() = items.count { it.checked }
}

class ShoppingViewModel(private val container: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(ShoppingUiState())
    val ui: StateFlow<ShoppingUiState> = _ui.asStateFlow()

    init {
        container.shoppingRepository.items
            .onEach { list -> _ui.update { it.copy(items = list) } }
            .launchIn(viewModelScope)
    }

    private val errorHandler = CoroutineExceptionHandler { _, e ->
        Log.e("PantrymonShopping", "Shopping action failed", e)
        _ui.update { it.copy(error = AiError.messageFor(e, container.localizedContext)) }
    }

    fun dismissError() {
        _ui.update { it.copy(error = null, errorRes = null) }
    }

    fun consumeMovedEvent() {
        _ui.update { it.copy(movedCountEvent = null) }
    }

    fun addQuickManual(rawName: String) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch(errorHandler) {
            container.shoppingRepository.addItem(ShoppingItem(name = trimmed))
        }
    }

    fun parseWithAi(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || _ui.value.busy) return
        viewModelScope.launch(errorHandler) {
            _ui.update { it.copy(busy = true, error = null, errorRes = null) }
            try {
                val drafts = container.parseShoppingText(trimmed)
                container.shoppingRepository.addItems(drafts, mergeIfMatching = true)
                _ui.update { it.copy(busy = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                _ui.update { it.copy(
                    busy = false,
                    error = e.message,
                    errorRes = if (e.message.isNullOrBlank()) R.string.shopping_parse_failed else null
                ) }
            } catch (e: Throwable) {
                ensureActive()
                _ui.update { it.copy(
                    busy = false,
                    error = e.localizedMessage,
                    errorRes = if (e.localizedMessage.isNullOrBlank()) R.string.shopping_parse_failed else null
                ) }
            }
        }
    }

    fun addBatch(names: List<String>) {
        viewModelScope.launch(errorHandler) {
            container.shoppingRepository.addItems(names.map { ShoppingItemDraft(name = it) })
        }
    }

    fun saveItem(item: ShoppingItem, isNew: Boolean) {
        viewModelScope.launch(errorHandler) {
            if (isNew) {
                container.shoppingRepository.addItem(item, mergeIfMatching = true)
            } else {
                container.shoppingRepository.updateItem(item)
            }
        }
    }

    fun toggleChecked(item: ShoppingItem) {
        viewModelScope.launch(errorHandler) {
            container.shoppingRepository.toggleChecked(item.id)
        }
    }

    fun deleteItem(item: ShoppingItem) {
        viewModelScope.launch(errorHandler) {
            container.shoppingRepository.deleteItem(item.id)
        }
    }

    fun clearChecked() {
        viewModelScope.launch(errorHandler) {
            container.shoppingRepository.clearChecked()
        }
    }

    fun moveCheckedToPantry() {
        viewModelScope.launch(errorHandler) {
            val moved = container.shoppingRepository.moveCheckedToPantry(container.pantryRepository)
            if (moved > 0) {
                _ui.update { it.copy(movedCountEvent = moved) }
            }
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ShoppingViewModel(container) as T
    }
}
