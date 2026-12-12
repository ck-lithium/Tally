package io.github.cklithium.tally.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.cklithium.tally.domain.formatNumber
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class ChartPoint(val id: String, val date: LocalDate, val value: Double, val thumb: String?)

/**
 * Hand-drawn line chart: one point per weigh-in, y-axis padded around the data (not from zero),
 * photo thumbnails drawn as 28 dp circles with an accent ring. Tap selects the nearest point.
 */
@Composable
fun WeightChart(
    points: List<ChartPoint>,
    from: LocalDate,
    to: LocalDate,
    unit: String,
    selectedId: String?,
    thumbs: Map<String, ImageBitmap>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val fmt = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    val description = if (points.isEmpty()) "No data in this range" else
        "Chart of ${points.size} values from ${formatNumber(points.first().value)} to ${formatNumber(points.last().value)} $unit"

    Canvas(
        modifier.fillMaxWidth().height(260.dp)
            .semantics { contentDescription = description }
            .pointerInput(points, from, to) {
                detectTapGestures { tap ->
                    val layout = ChartLayout(points, from, to, size.width.toFloat(), size.height.toFloat(), density)
                    points.minByOrNull { p ->
                        val o = layout.offset(p); abs(o.x - tap.x) + abs(o.y - tap.y) * 0.3f
                    }?.let { onSelect(it.id) }
                }
            },
    ) {
        val layout = ChartLayout(points, from, to, size.width, size.height, density)
        // Horizontal grid lines with value labels.
        layout.ticks().forEach { v ->
            val y = layout.y(v)
            drawLine(colors.outlineVariant, Offset(layout.left, y), Offset(size.width, y), strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            drawText(measurer, formatNumber(v), Offset(0f, y - 8.dp.toPx()), labelStyle)
        }
        // Date labels.
        drawText(measurer, from.format(fmt), Offset(layout.left, size.height - 14.dp.toPx()), labelStyle)
        val endLabel = measurer.measure(to.format(fmt), labelStyle)
        drawText(endLabel, topLeft = Offset(size.width - endLabel.size.width, size.height - 14.dp.toPx()))

        if (points.isEmpty()) return@Canvas
        val path = Path()
        points.forEachIndexed { i, p ->
            val o = layout.offset(p)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(path, colors.primary, style = Stroke(width = 2.5.dp.toPx()))

        val r = 14.dp.toPx()
        points.forEach { p ->
            val o = layout.offset(p)
            val selected = p.id == selectedId
            val img = p.thumb?.let { thumbs[it] }
            if (img != null) {
                val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(o, r)) }
                clipPath(circle) {
                    drawImage(
                        img,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(img.width, img.height),
                        dstOffset = IntOffset((o.x - r).roundToInt(), (o.y - r).roundToInt()),
                        dstSize = IntSize((2 * r).roundToInt(), (2 * r).roundToInt()),
                    )
                }
                drawCircle(colors.primary, r, o, style = Stroke(width = if (selected) 3.dp.toPx() else 1.5.dp.toPx()))
            } else {
                drawCircle(colors.surface, if (selected) 7.dp.toPx() else 5.dp.toPx(), o)
                drawCircle(colors.primary, if (selected) 7.dp.toPx() else 5.dp.toPx(), o, style = Stroke(width = 2.5.dp.toPx()))
                if (selected) drawCircle(colors.primary, 3.dp.toPx(), o)
            }
            if (selected) {
                drawLine(colors.primary.copy(alpha = 0.4f), Offset(o.x, layout.top), Offset(o.x, layout.bottom), strokeWidth = 1.dp.toPx())
            }
        }
    }
}

private class ChartLayout(
    val points: List<ChartPoint>, val from: LocalDate, val to: LocalDate, width: Float, height: Float, density: Float,
) {
    val left = 40f * density
    val right = width - 18f * density
    val top = 18f * density
    val bottom = height - 26f * density
    private val minV: Double
    private val maxV: Double

    init {
        val vs = points.map { it.value }
        val lo = vs.minOrNull() ?: 0.0
        val hi = vs.maxOrNull() ?: 1.0
        val pad = max(0.5, (hi - lo) * 0.15)
        minV = lo - pad
        maxV = hi + pad
    }

    private val span = max(1L, to.toEpochDay() - from.toEpochDay()).toFloat()

    fun x(d: LocalDate) = left + (right - left) * ((d.toEpochDay() - from.toEpochDay()) / span)
    fun y(v: Double) = (bottom - (bottom - top) * ((v - minV) / (maxV - minV))).toFloat()
    fun offset(p: ChartPoint) = Offset(x(p.date), y(p.value))

    /** 3–5 round tick values inside the padded range. */
    fun ticks(): List<Double> {
        val raw = (maxV - minV) / 4
        val step = listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0).firstOrNull { it >= raw } ?: 50.0
        val start = Math.ceil(minV / step) * step
        return generateSequence(start) { it + step }.takeWhile { it <= maxV }.toList()
    }
}

