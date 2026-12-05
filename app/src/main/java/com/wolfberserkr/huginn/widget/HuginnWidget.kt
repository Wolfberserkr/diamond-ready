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
private val Condensed = FontFamily.SansSerif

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
        val asOf = snapshot?.let { repo.asOfLabel(it) }
        provideContent {
            val size = LocalSize.current
            val widgetSize = sizeFor(size.width.value.toInt(), size.height.value.toInt())
            GlanceTheme { WidgetBody(widgetContent(widgetSize, snapshot, signedOut, asOf), widgetSize) }
        }
    }
}

@Composable
private fun WidgetBody(c: WidgetContent, size: WidgetSize) {
    val open: Action = actionStartActivity<MainActivity>()
    Column(
        modifier = GlanceModifier.fillMaxSize().background(cp(Black)).padding(8.dp).clickable(open),
    ) {
        when {
            c.signedOut -> Text("Sign in to Huginn", style = TextStyle(color = cp(Amber), fontSize = 16.sp))
            !c.hasData -> Text("No data yet", style = TextStyle(color = cp(Muted), fontSize = 14.sp))
            else -> Content(c, size)
        }
    }
}

@Composable
private fun Content(c: WidgetContent, size: WidgetSize) {
    // Before the morning's sleep sync the day has no readiness: "--" and "WAITING" in muted grey, rest as usual.
    val bandColor = c.band?.color() ?: if (c.score == null) Muted else Amber
    // Height budget at the 110dp minimum cell: 8dp padding top and bottom leaves 94dp. Line heights are ~1.2 x sp.
    // SMALL : score 36sp (43) + band/level row 14sp (17) + as-of 10sp (12) = 72dp.
    // MEDIUM: header row 32sp (38) + metrics (16) + stats (16) + next/as-of row (16) = 86dp.
    // LARGE (250dp, 234 usable): header 38 + metrics 16 + stats 16 + gap 4 + 6 rows x 20 + as-of 12 = 206dp.
    if (size == WidgetSize.SMALL) {
        Text(c.scoreText, style = numerals(bandColor, 36))
        Row {
            Text(c.bandLabel, style = label(bandColor), maxLines = 1)
            c.level?.let {
                Spacer(GlanceModifier.width(6.dp))
                Text("LVL $it", style = label(Amber), maxLines = 1)
            }
        }
        c.asOf?.let { Text(it, style = small(), maxLines = 1) }
        return
    }
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.Bottom) {
        Text(c.scoreText, style = numerals(bandColor, 32))
        Spacer(GlanceModifier.width(6.dp))
        Text(c.bandLabel, style = label(bandColor), maxLines = 1)
        c.forecast?.let {
            Spacer(GlanceModifier.width(10.dp))
            Text("tmrw $it", style = label(OnDark), maxLines = 1)
        }
        Spacer(GlanceModifier.width(10.dp))
        c.level?.let { Text("LVL $it", style = label(Amber), maxLines = 1) }
    }
    c.metrics?.let { Text(it, style = body(), maxLines = 1) }
    c.stats?.let { Text(it, style = body(Amber), maxLines = 1) }
    if (size == WidgetSize.MEDIUM) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            Text(c.next?.let { "Next: $it" }.orEmpty(), style = body(), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            c.asOf?.let { Text(it, style = small(), maxLines = 1) }
        }
    } else {
        Spacer(GlanceModifier.padding(top = 4.dp))
        c.checklist.forEach { ChecklistRow(it) }
        c.asOf?.let { Text(it, style = small(), maxLines = 1) }
    }
}

@Composable
private fun ChecklistRow(item: ChecklistItem) {
    // Weigh items open the app (the entry sheet lives there); only plain tappable items tick in place.
    val tickable = item.tappable && item.group != "weigh"
    val mod = if (tickable) {
        GlanceModifier.fillMaxWidth().padding(vertical = 2.dp)
            .clickable(actionRunCallback<TickActionCallback>(actionParametersOf(ItemIdKey to item.id)))
    } else {
        GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(actionStartActivity<MainActivity>())
    }
    Row(modifier = mod) {
        Text(if (item.done) "☑" else "☐", style = body(if (item.done) Muted else Amber))
        Spacer(GlanceModifier.width(6.dp))
        Text(item.label, style = body(if (item.done) Muted else OnDark), maxLines = 1)
    }
}

private fun numerals(color: Color, sp: Int) =
    TextStyle(color = cp(color), fontSize = sp.sp, fontWeight = FontWeight.Bold, fontFamily = Condensed)

private fun label(color: Color) =
    TextStyle(color = cp(color), fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Condensed)

private fun body(color: Color = OnDark) = TextStyle(color = cp(color), fontSize = 13.sp, fontFamily = Condensed)

private fun small() = TextStyle(color = cp(Muted), fontSize = 10.sp)
