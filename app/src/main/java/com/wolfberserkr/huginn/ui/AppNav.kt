package com.wolfberserkr.huginn.ui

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.stats.StatsScreen
import com.wolfberserkr.huginn.ui.today.TodayScreen
import com.wolfberserkr.huginn.ui.trends.TrendsScreen
import androidx.compose.material3.MaterialTheme

private val TABS = listOf("Today", "Stats", "Trends")

@Composable
fun AppNav() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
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
            when (selected) {
                0 -> TodayScreen()
                1 -> StatsScreen()
                else -> TrendsScreen()
            }
        }
    }
}
