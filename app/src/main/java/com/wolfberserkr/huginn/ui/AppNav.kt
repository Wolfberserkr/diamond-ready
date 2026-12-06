package com.wolfberserkr.huginn.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wolfberserkr.huginn.ui.motion.Motion
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.stats.StatsScreen
import com.wolfberserkr.huginn.ui.today.TodayScreen
import com.wolfberserkr.huginn.ui.trends.TrendsScreen
import androidx.compose.material3.MaterialTheme

private val TABS = listOf("Today", "Stats", "Trends")

@Composable
fun AppNav(tabRequest: Int? = null, onTabShown: () -> Unit = {}, levelUps: LevelUpViewModel = viewModel()) {
    // Start on a requested tab (a cold start from the stats widget) so Today never flashes first.
    var selected by rememberSaveable { mutableIntStateOf(tabRequest ?: 0) }
    // A widget asked for a tab (the stats widget opens Stats): select it once, then clear the request.
    LaunchedEffect(tabRequest) {
        tabRequest?.let {
            selected = it
            onTabShown()
        }
    }
    Scaffold(
        containerColor = Black,
        bottomBar = {
            NavigationBar(containerColor = Black) {
                TABS.forEachIndexed { i, title ->
                    NavigationBarItem(
                        selected = selected == i,
                        onClick = { selected = i },
                        icon = {},
                        label = { Text(title, style = MaterialTheme.typography.titleMedium) },
                        alwaysShowLabel = true,
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).background(Black)) {
            // Screens remount on each switch, so their entrance animations replay.
            Crossfade(targetState = selected, animationSpec = tween(Motion.TAB_MS), label = "tab") { tab ->
                when (tab) {
                    0 -> TodayScreen()
                    1 -> StatsScreen()
                    else -> TrendsScreen()
                }
            }
            val levelUp by levelUps.current.collectAsStateWithLifecycle()
            LevelUpBanner(levelUp, levelUps::dismiss, Modifier.align(Alignment.TopCenter))
        }
    }
}
