package com.wolfberserkr.huginn.ui

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.data.StatRow
import com.wolfberserkr.huginn.core.ui.LevelUp
import com.wolfberserkr.huginn.core.ui.levelUps
import com.wolfberserkr.huginn.core.ui.message
import com.wolfberserkr.huginn.ui.motion.Motion
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.OnDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Queues an in-app banner for every level gained between one snapshot and the next (cached -> fresh at
 * launch, or a refresh while open). The first snapshot seen has nothing to compare with, so it gives none.
 */
class LevelUpViewModel : ViewModel() {
    private val queue = MutableStateFlow<List<LevelUp>>(emptyList())
    private val _current = MutableStateFlow<LevelUp?>(null)
    val current: StateFlow<LevelUp?> = _current

    init {
        viewModelScope.launch {
            var previous: List<StatRow>? = null
            AppGraph.repository.snapshot.filterNotNull().collect { snap ->
                val ups = levelUps(previous, snap.stats)
                previous = snap.stats
                if (ups.isNotEmpty()) {
                    queue.update { it + ups }
                    if (_current.value == null) next()
                }
            }
        }
    }

    /**
     * Dismisses [up] if it is still the one showing (a tap and the hold timer can race), then shows the
     * next one after the banner has slid away, so queued banners never just swap text.
     */
    fun dismiss(up: LevelUp) {
        if (_current.value != up) return
        _current.value = null
        viewModelScope.launch {
            delay(Motion.BANNER_SLIDE_MS.toLong())
            if (_current.value == null) next()
        }
    }

    private fun next() {
        val q = queue.value
        _current.value = q.firstOrNull()
        queue.value = q.drop(1)
    }
}

/** Slides down from the top for a few seconds, e.g. "STRENGTH reached level 4"; tap dismisses. */
@Composable
fun LevelUpBanner(up: LevelUp?, onDismiss: (LevelUp) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    // Keep the last text while the banner slides away.
    var shown by remember { mutableStateOf(up) }
    if (up != null) shown = up
    LaunchedEffect(up) {
        if (up != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(Motion.BANNER_HOLD_MS)
            onDismiss(up)
        }
    }
    AnimatedVisibility(
        visible = up != null,
        modifier = modifier,
        enter = slideInVertically(tween(Motion.BANNER_SLIDE_MS)) { -it } + fadeIn(tween(Motion.BANNER_SLIDE_MS)),
        exit = slideOutVertically(tween(Motion.BANNER_SLIDE_MS)) { -it } + fadeOut(tween(Motion.BANNER_SLIDE_MS)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A1A1A))
                // Announced when it slides in, without interrupting what TalkBack is reading.
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .clickable(onClickLabel = "Dismiss") { up?.let(onDismiss) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(Amber))
            Text(
                shown?.message().orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                color = OnDark,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            )
        }
    }
}
