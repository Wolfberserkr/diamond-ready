package com.wolfberserkr.huginn.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.size
import androidx.glance.layout.height
import androidx.glance.layout.RowScope
import androidx.glance.layout.Box
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.MainActivity
import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.SessionState
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.widget.WidgetContent
import com.wolfberserkr.huginn.core.widget.WidgetSize
import com.wolfberserkr.huginn.core.widget.sizeFor
import com.wolfberserkr.huginn.core.widget.widgetContent
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.OnDark
import com.wolfberserkr.huginn.ui.theme.color
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

// Glance cannot load bundled font files. The system "sans-serif-condensed" family is unsafe: some launchers and
// OEM font themes map it to a decorative face (circled capitals and digits), so numerals use the default sans.
private val Numerals = FontFamily.SansSerif

private fun cp(c: Color) = ColorProvider(c)

class HuginnWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 250.dp)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = AppGraph.repository
        val snapshot: Snapshot? = repo.snapshot.value ?: try {
            repo.loadCached()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        // "Sign in" only for a definite sign-out (no session, revoked, rejected by the server, or a SIGNED_OUT
        // background refresh, all of which raise AppGraph.authGate). Offline, refresh failure or a session still
        // loading (timeout, UNKNOWN) keep the cached snapshot, the same rule as the app's launch.
        val signedOut = try {
            AppGraph.authGate.signedOut.value ||
                (withTimeoutOrNull(3_000) { AppGraph.api.sessionState() } ?: SessionState.UNKNOWN) == SessionState.SIGNED_OUT
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false // unknown: fall back to the cache
        }
        provideContent {
            val size = LocalSize.current
            val widgetSize = sizeFor(size.width.value.toInt(), size.height.value.toInt())
            GlanceTheme { WidgetBody(widgetContent(widgetSize, snapshot, signedOut), widgetSize) }
        }
    }
}

@Composable
private fun WidgetBody(c: WidgetContent, size: WidgetSize) {
    val open: Action = actionStartActivity<MainActivity>()
    Column(
        modifier = GlanceModifier.fillMaxSize().background(cp(Black)).padding(8.dp).clickable(open),
        verticalAlignment = if (size == WidgetSize.LARGE) Alignment.Vertical.Top else Alignment.Vertical.CenterVertically,
        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
    ) {
        when {
            c.signedOut -> Text("Sign in to Huginn", style = TextStyle(color = cp(Amber), fontSize = 16.sp))
            !c.hasData -> Text("No data yet", style = TextStyle(color = cp(Muted), fontSize = 14.sp))
            size == WidgetSize.SMALL -> Small(c)
            else -> {
                Tiles(c)
                if (size == WidgetSize.LARGE) Checklist(c)
            }
        }
    }
}

// Height budget at the 110dp minimum cell: 8dp padding top and bottom leaves 94dp. Line heights are ~1.2 x sp.
// SMALL : score 44sp (53) + band 12sp (15) + gap 6 + bar 4 = 78dp.
// MEDIUM: one row of tiles, number 36sp (43) + label 12sp (15) = 58dp.
// LARGE (250dp, 234 usable): tiles 58 + gap 8 + rule 1 + gap 4 + 4 rows x (18 + 16 padding) = 207dp.

/** 2x2: the score in its band colour, the band, and a thin zone bar. */
@Composable
private fun Small(c: WidgetContent) {
    val color = scoreColor(c)
    Text(c.scoreText, style = numerals(color, 44), maxLines = 1)
    Text(c.bandLabel, style = label(color), maxLines = 1)
    Spacer(GlanceModifier.height(6.dp))
    LinearProgressIndicator(
        progress = c.scoreProgress,
        modifier = GlanceModifier.fillMaxWidth().height(4.dp),
        color = cp(color),
        backgroundColor = cp(Track),
    )
}

/** Score, tomorrow's forecast and overall level as three big numbers, nothing else. */
@Composable
private fun Tiles(c: WidgetContent) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
        Tile(c.scoreText, c.bandLabel, scoreColor(c), labelColor = scoreColor(c))
        Tile(c.forecastText, "TMRW", OnDark)
        Tile(c.level?.toString() ?: "--", "LVL", Amber)
    }
}

@Composable
private fun RowScope.Tile(value: String, caption: String, color: Color, labelColor: Color = Muted) {
    Column(modifier = GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.Horizontal.CenterHorizontally) {
        Text(value, style = numerals(color, 36), maxLines = 1)
        Text(caption, style = label(labelColor), maxLines = 1)
    }
}

/** 4x4: up to four unfinished items as big tap rows, or a quiet "all done". */
@Composable
private fun Checklist(c: WidgetContent) {
    Spacer(GlanceModifier.height(8.dp))
    Box(modifier = GlanceModifier.fillMaxWidth().height(1.dp).background(cp(Track))) {}
    Spacer(GlanceModifier.height(4.dp))
    if (c.allDone) {
        Text("All done for today", style = TextStyle(color = cp(Muted), fontSize = 15.sp), modifier = GlanceModifier.padding(vertical = 8.dp))
    }
    c.checklist.forEach { ChecklistRow(it) }
}

@Composable
private fun ChecklistRow(item: ChecklistItem) {
    // Weigh items open the app (the entry sheet lives there); only plain tappable items tick in place.
    val tickable = item.tappable && item.group != "weigh"
    val action = if (tickable) {
        actionRunCallback<TickActionCallback>(actionParametersOf(ItemIdKey to item.id))
    } else {
        actionStartActivity<MainActivity>()
    }
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 8.dp).clickable(action),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        // An empty box drawn from two squares, so it never depends on a font having a checkbox glyph.
        Box(modifier = GlanceModifier.size(14.dp).background(cp(Amber)), contentAlignment = Alignment.Center) {
            Box(modifier = GlanceModifier.size(10.dp).background(cp(Black))) {}
        }
        Spacer(GlanceModifier.width(10.dp))
        Text(item.label, style = TextStyle(color = cp(OnDark), fontSize = 15.sp), maxLines = 1)
    }
}

/** Band colour; grey "--" while the day waits for sleep data. */
private fun scoreColor(c: WidgetContent): Color = c.band?.color() ?: if (c.score == null) Muted else Amber

private val Track = Color(0xFF2A2A2A)

private fun numerals(color: Color, sp: Int) =
    TextStyle(color = cp(color), fontSize = sp.sp, fontWeight = FontWeight.Bold, fontFamily = Numerals)

private fun label(color: Color) =
    TextStyle(color = cp(color), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = Numerals)
