package com.youramon.pantryramon.ui.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.youramon.pantryramon.AppContainer
import com.youramon.pantryramon.R
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.ShoppingItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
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
            .onEach { list -> _ui.value = _ui.value.copy(items = list) }
            .launchIn(viewModelScope)
    }

    fun dismissError() {
        _ui.value = _ui.value.copy(error = null, errorRes = null)
    }

    fun consumeMovedEvent() {
        _ui.value = _ui.value.copy(movedCountEvent = null)
    }

    fun addQuickManual(rawName: String) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            container.shoppingRepository.addItem(ShoppingItem(name = trimmed))
        }
    }

    fun parseWithAi(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || _ui.value.busy) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, error = null, errorRes = null)
            try {
                val drafts = container.parseShoppingText(trimmed)
                container.shoppingRepository.addItems(drafts, mergeIfMatching = true)
                _ui.value = _ui.value.copy(busy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                _ui.value = _ui.value.copy(
                    busy = false,
                    error = e.message,
                    errorRes = if (e.message.isNullOrBlank()) R.string.shopping_parse_failed else null
                )
            } catch (e: Throwable) {
                ensureActive()
                _ui.value = _ui.value.copy(
                    busy = false,
                    error = e.localizedMessage,
                    errorRes = if (e.localizedMessage.isNullOrBlank()) R.string.shopping_parse_failed else null
                )
            }
        }
    }

    fun saveItem(item: ShoppingItem, isNew: Boolean) {
        viewModelScope.launch {
            if (isNew) {
                container.shoppingRepository.addItem(item, mergeIfMatching = true)
            } else {
                container.shoppingRepository.updateItem(item)
            }
        }
    }

    fun toggleChecked(item: ShoppingItem) {
        viewModelScope.launch {
            container.shoppingRepository.toggleChecked(item.id)
        }
    }

    fun deleteItem(item: ShoppingItem) {
        viewModelScope.launch {
            container.shoppingRepository.deleteItem(item.id)
        }
    }

    fun clearChecked() {
        viewModelScope.launch {
            container.shoppingRepository.clearChecked()
        }
    }

    fun moveCheckedToPantry() {
        viewModelScope.launch {
            val moved = container.shoppingRepository.moveCheckedToPantry(container.pantryRepository)
            if (moved > 0) {
                _ui.value = _ui.value.copy(movedCountEvent = moved)
            }
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ShoppingViewModel(container) as T
    }
}
