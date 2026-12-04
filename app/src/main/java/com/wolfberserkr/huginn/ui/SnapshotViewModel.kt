package com.wolfberserkr.huginn.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.data.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Read-only view of the cached snapshot for Stats and Trends, with the same compute-then-fetch pull-to-refresh as Today. */
class SnapshotViewModel : ViewModel() {
    val snapshot: StateFlow<Snapshot?> = AppGraph.repository.snapshot

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    init {
        viewModelScope.launch { AppGraph.repository.loadCached() }
    }

    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                try {
                    AppGraph.api.compute()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // fall through to a plain fetch; Today surfaces compute errors
                }
                AppGraph.repository.refresh()
            } finally {
                _refreshing.value = false
            }
        }
    }
}
