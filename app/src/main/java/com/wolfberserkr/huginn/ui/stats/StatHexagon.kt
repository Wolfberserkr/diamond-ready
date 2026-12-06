package com.wolfberserkr.huginn.ui.stats

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.core.ui.Hexagon
import com.wolfberserkr.huginn.ui.motion.animatedValue
import com.wolfberserkr.huginn.ui.motion.rememberEntrance
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Muted
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The six stats as one shape: axis 0 points up, then clockwise every 60°. Faint rings mark whole levels;
 * the amber shape grows from the centre on open and glides to new values after a refresh.
 */
@Composable
fun StatHexagon(hex: Hexagon, modifier: Modifier = Modifier, description: String = "", onAxis: (Int) -> Unit = {}) {
    val entrance by rememberEntrance()
    val values = hex.axes.map { animatedValue(it.value / hex.scaleMax) }
    val measurer = rememberTextMeasurer()
    val tagStyle = MaterialTheme.typography.labelMedium.copy(color = Muted)
    val n = hex.axes.size
    val tap by rememberUpdatedState(onAxis)
    Box(
        // One spoken summary; the stat cards below are the screen-reader way into each stat.
        modifier.fillMaxWidth().height(240.dp).clearAndSetSemantics {
            role = Role.Image
            if (description.isNotEmpty()) contentDescription = description
        }.pointerInput(n) {
            // The nearest corner by angle from the centre: axis 0 points up, then clockwise every 60°. Only taps on the
            // shape or its labels count: not the centre (no clear direction) and not the empty space beside it.
            detectTapGestures { p ->
                if (n == 0) return@detectTapGestures
                val dx = p.x - size.width / 2f
                val dy = p.y - size.height / 2f
                val outer = min(size.width, size.height) / 2f - 22.dp.toPx()
                val dist = sqrt(dx * dx + dy * dy)
                if (dist < 16.dp.toPx() || dist > outer + 34.dp.toPx()) return@detectTapGestures
                val a = atan2(dy, dx) + PI / 2
                val step = 2 * PI / n
                tap((((a % (2 * PI) + 2 * PI) % (2 * PI)) / step).roundToInt() % n)
            }
        },
    ) {
        Canvas(Modifier.fillMaxWidth().height(240.dp)) {
            val c = Offset(size.width / 2, size.height / 2)
            val outer = min(size.width, size.height) / 2 - 22.dp.toPx()
            fun point(i: Int, r: Float): Offset {
                val a = -PI / 2 + 2 * PI * i / n
                return Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
            }
            fun polygon(radius: (Int) -> Float) = Path().apply {
                for (i in 0 until n) point(i, radius(i)).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
                close()
            }
            val faint = Muted.copy(alpha = 0.25f)
            for (level in 1..hex.scaleMax) drawPath(polygon { outer * level / hex.scaleMax }, faint, style = Stroke(1.dp.toPx()))
            for (i in 0 until n) drawLine(faint, c, point(i, outer), 1.dp.toPx())
            val shape = polygon { i -> outer * values[i].coerceIn(0f, 1f) * entrance }
            drawPath(shape, Amber.copy(alpha = 0.25f))
            drawPath(shape, Amber, style = Stroke(2.dp.toPx()))
            hex.axes.forEachIndexed { i, axis ->
                if (axis.fading) drawCircle(Muted, 3.dp.toPx(), point(i, outer * values[i].coerceIn(0f, 1f) * entrance))
                val layout = measurer.measure(axis.tag, tagStyle)
                val tip = point(i, outer + 12.dp.toPx())
                drawText(layout, topLeft = Offset(tip.x - layout.size.width / 2, tip.y - layout.size.height / 2))
            }
        }
    }
}
