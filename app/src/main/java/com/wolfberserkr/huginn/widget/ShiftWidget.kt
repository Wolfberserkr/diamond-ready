package com.wolfberserkr.huginn.widget

import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.wolfberserkr.huginn.core.a11y.shiftSpoken
import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.MainActivity
import com.wolfberserkr.huginn.core.sleep.nextShift
import com.wolfberserkr.huginn.core.sleep.shiftWidgetText
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.Muted
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId

/** "Next shift in 3h 20m" over "Night · 21:00–05:00", from the cached roster. Tapping it opens Today. */
class ShiftWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 40.dp), DpSize(250.dp, 40.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        AppGraph.init(context)
        val repo = AppGraph.repository
        val shifts = try {
            (repo.snapshot.value ?: repo.loadCached())?.shifts
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val now = Instant.now()
        val (first, second) = if (shifts == null) "Shifts not loaded yet" to "" else shiftWidgetText(nextShift(shifts, now), now, ZoneId.systemDefault())
        provideContent {
            val wide = LocalSize.current.width >= 250.dp
            Column(
                modifier = GlanceModifier.fillMaxSize().background(ColorProvider(Black)).padding(horizontal = 10.dp, vertical = 6.dp)
                    .clickable(actionStartActivity<MainActivity>())
                    .semantics { contentDescription = shiftSpoken(first, second) },
                verticalAlignment = Alignment.Vertical.CenterVertically,
                horizontalAlignment = Alignment.Horizontal.Start,
            ) {
                Text(first, style = TextStyle(color = ColorProvider(Amber), fontSize = if (wide) 18.sp else 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                if (second.isNotEmpty()) Text(second, style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp), maxLines = 1)
            }
        }
    }
}
