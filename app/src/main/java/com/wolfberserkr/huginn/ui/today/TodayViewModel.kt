package com.wolfberserkr.huginn.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.today.TodayController
import com.wolfberserkr.huginn.core.today.TodayState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Thin wrapper over [TodayController]; all logic lives in :core. */
class TodayViewModel : ViewModel() {
    private val _showWeigh = MutableStateFlow(false)
    /** True while the (placeholder) weigh-in entry dialog should show. The real sheet arrives in Task 7. */
    val showWeigh: StateFlow<Boolean> = _showWeigh

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    private val controller = TodayController(AppGraph.repository, AppGraph.api, viewModelScope) { _showWeigh.value = true }

    val state: StateFlow<TodayState> = controller.state

    init {
        viewModelScope.launch {
            AppGraph.repository.loadCached()
            refresh()
        }
    }

    fun onTick(itemId: String) = controller.onTick(itemId)

    fun dismissWeigh() { _showWeigh.value = false }

    fun clearError() = controller.clearError()

    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        val job = controller.refresh()
        viewModelScope.launch {
            job.join()
            _refreshing.value = false
        }
    }
}
