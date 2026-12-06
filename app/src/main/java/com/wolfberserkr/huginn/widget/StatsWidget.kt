package com.wolfberserkr.huginn.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wolfberserkr.huginn.MainActivity
import com.wolfberserkr.huginn.core.ui.EXTRA_TAB
import com.wolfberserkr.huginn.core.ui.TAB_STATS
import com.wolfberserkr.huginn.core.widget.StatCell
import com.wolfberserkr.huginn.core.widget.StatsWidgetContent
import com.wolfberserkr.huginn.core.widget.isWide
import com.wolfberserkr.huginn.core.widget.statsWidgetContent
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.OnDark
import com.wolfberserkr.huginn.ui.theme.Red

private fun cp(c: Color) = ColorProvider(c)

// Same face as the Huginn widget: system sans, never "sans-serif-condensed" (some launchers swap in decorative glyphs).
private val Numerals = FontFamily.SansSerif
private val Track = Color(0xFF2A2A2A)

/** The six stat levels (STR..ORD) as a 3x2 grid; from 4x2 the overall level beside it and an XP bar per stat. */
class StatsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (snapshot, signedOut) = widgetState()
        val content = statsWidgetContent(snapshot, signedOut)
        // Single top + clear top: with the app already open, the tap lands in onNewIntent and switches tabs.
        val open = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_TAB, TAB_STATS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        provideContent {
            val wide = isWide(LocalSize.current.width.value.toInt())
            GlanceTheme {
                Column(
                    modifier = GlanceModifier.fillMaxSize().background(cp(Black)).padding(8.dp)
                        .clickable(actionStartActivity(open))
                        .semantics { contentDescription = content.description },
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                    horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                ) { Body(content, wide) }
            }
        }
    }
}

@Composable
private fun Body(c: StatsWidgetContent, wide: Boolean) {
    when {
        c.signedOut -> Text("Sign in to Huginn", style = TextStyle(color = cp(Amber), fontSize = 16.sp))
        !c.hasData -> Text("No data yet", style = TextStyle(color = cp(Muted), fontSize = 14.sp))
        wide -> Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            Column(modifier = GlanceModifier.width(76.dp), horizontalAlignment = Alignment.Horizontal.CenterHorizontally) {
                Text(c.overall?.toString() ?: "--", style = numerals(Amber, 40), maxLines = 1)
                Text("LVL", style = label(Amber), maxLines = 1)
            }
            Column(modifier = GlanceModifier.defaultWeight()) { Grid(c.cells, bars = true) }
        }
        else -> Grid(c.cells, bars = false)
    }
}

// Height budget at the 110 dp minimum (94 usable): two rows of number 24sp (29) + tag 11sp (13) = 84 dp; with bars,
// number 20sp (24) + tag (13) + gap 2 + bar 3 = 42 per row, 84 dp.
@Composable
private fun Grid(cells: List<StatCell>, bars: Boolean) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        cells.chunked(3).forEachIndexed { i, row ->
            if (i > 0) Spacer(GlanceModifier.height(4.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                row.forEach { cell ->
                    Column(modifier = GlanceModifier.defaultWeight().padding(horizontal = 3.dp), horizontalAlignment = Alignment.Horizontal.CenterHorizontally) {
                        Text(cell.level.toString(), style = numerals(OnDark, if (bars) 20 else 24), maxLines = 1)
                        Text(cell.tag, style = label(if (cell.fading) Red else Muted), maxLines = 1)
                        if (bars) {
                            Spacer(GlanceModifier.height(2.dp))
                            LinearProgressIndicator(
                                progress = cell.progress,
                                modifier = GlanceModifier.fillMaxWidth().height(3.dp),
                                color = cp(Amber),
                                backgroundColor = cp(Track),
                            )
                        }
                    }
                }
                // Keep the columns aligned when a row has fewer than three stats.
                repeat(3 - row.size) { Column(modifier = GlanceModifier.defaultWeight()) {} }
            }
        }
    }
}

private fun numerals(color: Color, sp: Int) =
    TextStyle(color = cp(color), fontSize = sp.sp, fontWeight = FontWeight.Bold, fontFamily = Numerals)

private fun label(color: Color) =
    TextStyle(color = cp(color), fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = Numerals)
