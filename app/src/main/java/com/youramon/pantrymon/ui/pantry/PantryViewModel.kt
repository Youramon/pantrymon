package com.youramon.pantrymon.ui.pantry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.integration.OpenFoodFactsClient
import com.youramon.pantrymon.model.PantryFreshness
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryItemDraft
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

enum class PantryFilter {
    ALL,
    FRIDGE,
    FREEZER,
    PANTRY,
    EXPIRING
}

data class PantryUiState(
    val items: List<PantryItem> = emptyList(),
    val filter: PantryFilter = PantryFilter.ALL,
    val searchQuery: String = "",
    val busy: Boolean = false,
    val pendingDrafts: List<PantryItemDraft>? = null,
    val error: String? = null,
    val errorRes: Int? = null
) {
    val expiringCount: Int
        get() = items.count {
            val f = it.freshness()
            f == PantryFreshness.EXPIRED || f == PantryFreshness.EXPIRING_SOON
        }

    val filteredItems: List<PantryItem>
        get() {
            val q = searchQuery.trim().lowercase()
            return items
                .asSequence()
                .filter { item ->
                    when (filter) {
                        PantryFilter.ALL -> true
                        PantryFilter.FRIDGE -> item.location == PantryLocation.FRIDGE
                        PantryFilter.FREEZER -> item.location == PantryLocation.FREEZER
                        PantryFilter.PANTRY -> item.location == PantryLocation.PANTRY
                        PantryFilter.EXPIRING -> {
                            val f = item.freshness()
                            f == PantryFreshness.EXPIRED || f == PantryFreshness.EXPIRING_SOON
                        }
                    }
                }
                .filter { item ->
                    q.isEmpty() ||
                        item.name.lowercase().contains(q) ||
                        item.notes?.lowercase()?.contains(q) == true
                }
                .sortedWith(
                    compareBy<PantryItem> { it.daysUntilExpiry() ?: Long.MAX_VALUE }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                )
                .toList()
        }
}

class PantryViewModel(private val container: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(PantryUiState())
    val ui: StateFlow<PantryUiState> = _ui.asStateFlow()

    init {
        container.pantryRepository.items
            .onEach { list -> _ui.value = _ui.value.copy(items = list) }
            .launchIn(viewModelScope)
    }

    fun setFilter(filter: PantryFilter) {
        _ui.value = _ui.value.copy(filter = filter)
    }

    fun setSearchQuery(query: String) {
        _ui.value = _ui.value.copy(searchQuery = query)
    }

    fun dismissError() {
        _ui.value = _ui.value.copy(error = null, errorRes = null)
    }

    fun parseText(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || _ui.value.busy) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, error = null, errorRes = null)
            try {
                val drafts = container.parsePantryText(trimmed)
                _ui.value = _ui.value.copy(busy = false, pendingDrafts = drafts)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                _ui.value = _ui.value.copy(
                    busy = false,
                    error = e.message,
                    errorRes = if (e.message.isNullOrBlank()) R.string.pantry_parse_failed else null
                )
            } catch (e: Throwable) {
                ensureActive()
                _ui.value = _ui.value.copy(
                    busy = false,
                    error = e.localizedMessage,
                    errorRes = if (e.localizedMessage.isNullOrBlank()) R.string.pantry_parse_failed else null
                )
            }
        }
    }

    fun parseImages(images: List<ByteArray>, note: String? = null) {
        if (images.isEmpty() || _ui.value.busy) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, error = null, errorRes = null)
            try {
                val drafts = container.parsePantryImages(images, note)
                _ui.value = _ui.value.copy(busy = false, pendingDrafts = drafts)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                ensureActive()
                _ui.value = _ui.value.copy(
                    busy = false,
                    error = e.localizedMessage,
                    errorRes = if (e.localizedMessage.isNullOrBlank()) R.string.pantry_parse_failed else null
                )
            }
        }
    }

    fun lookupBarcode(barcode: String) {
        if (barcode.isBlank() || _ui.value.busy) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, error = null, errorRes = null)
            try {
                val draft = OpenFoodFactsClient.lookup(barcode)
                ensureActive()
                _ui.value = _ui.value.copy(busy = false, pendingDrafts = listOf(draft))
            } catch (e: CancellationException) {
                throw e
            } catch (e: OpenFoodFactsClient.LookupException) {
                ensureActive()
                val errRes = when (e.failure) {
                    OpenFoodFactsClient.LookupFailure.INVALID_BARCODE -> R.string.barcode_error_invalid
                    OpenFoodFactsClient.LookupFailure.NOT_FOUND -> R.string.barcode_error_not_found
                    OpenFoodFactsClient.LookupFailure.RATE_LIMITED -> R.string.barcode_error_rate_limited
                    else -> R.string.barcode_error_lookup_failed
                }
                _ui.value = _ui.value.copy(busy = false, errorRes = errRes)
            } catch (_: Throwable) {
                ensureActive()
                _ui.value = _ui.value.copy(busy = false, errorRes = R.string.barcode_error_lookup_failed)
            }
        }
    }

    fun toggleDraftSelected(index: Int) {
        val current = _ui.value.pendingDrafts ?: return
        if (index !in current.indices) return
        _ui.value = _ui.value.copy(
            pendingDrafts = current.toMutableList().also {
                it[index] = it[index].copy(selected = !it[index].selected)
            }
        )
    }

    fun updateDraft(index: Int, updated: PantryItemDraft) {
        val current = _ui.value.pendingDrafts ?: return
        if (index !in current.indices) return
        _ui.value = _ui.value.copy(
            pendingDrafts = current.toMutableList().also { it[index] = updated }
        )
    }

    fun confirmDrafts() {
        val drafts = _ui.value.pendingDrafts ?: return
        _ui.value = _ui.value.copy(pendingDrafts = null)
        viewModelScope.launch {
            container.pantryRepository.addItems(drafts)
        }
    }

    fun dismissDrafts() {
        _ui.value = _ui.value.copy(pendingDrafts = null)
    }

    fun addBatch(names: List<String>) {
        viewModelScope.launch {
            container.pantryRepository.addItems(names.map { PantryItemDraft(name = it) }, mergeIfMatching = false)
        }
    }

    fun saveItem(item: PantryItem, isNew: Boolean) {
        viewModelScope.launch {
            if (isNew) {
                container.pantryRepository.addItem(item, mergeIfMatching = false)
            } else {
                container.pantryRepository.updateItem(item)
            }
        }
    }

    fun stepQuantity(item: PantryItem, direction: Int) {
        val step = PantryUnits.stepFor(item.unit) * direction
        viewModelScope.launch {
            container.pantryRepository.adjustQuantity(item.id, step)
        }
    }

    fun deleteItem(item: PantryItem) {
        viewModelScope.launch {
            container.pantryRepository.deleteItem(item.id)
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            container.pantryRepository.clearAll()
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PantryViewModel(container) as T
    }
}
