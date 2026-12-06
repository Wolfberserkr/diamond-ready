package com.wolfberserkr.huginn.ui.today

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.wolfberserkr.huginn.core.a11y.dialSpoken
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.Readiness
import com.wolfberserkr.huginn.ui.motion.animatedValue
import com.wolfberserkr.huginn.ui.motion.countText
import com.wolfberserkr.huginn.ui.motion.rememberEntrance
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.color

/** Arc dial: score numeral in the band color, optional "calibrating" tag. The arc sweeps up and the numeral counts up on open. */
@Composable
fun ReadinessDial(readiness: Readiness, modifier: Modifier = Modifier) {
    val band = Band.parse(readiness.band) ?: Band.forScore(readiness.score)
    val bandColor = band.color()
    val entrance by rememberEntrance()
    val shown = animatedValue(readiness.score.coerceIn(0, 100).toFloat()) * entrance
    // TalkBack reads the final score once, never the count-up.
    Box(modifier = modifier.size(200.dp).clearAndSetSemantics { contentDescription = dialSpoken(readiness) }, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(200.dp)) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(Color(0xFF1E1E1E), 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            val sweep = 270f * shown / 100f
            drawArc(bandColor, 135f, sweep, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(countText(shown), style = MaterialTheme.typography.displayLarge, color = bandColor)
            Text(band.wire.uppercase(), style = MaterialTheme.typography.titleMedium, color = bandColor)
            if (readiness.calibrating) {
                Text("calibrating", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }
    }
}
