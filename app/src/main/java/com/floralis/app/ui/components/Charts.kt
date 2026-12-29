package com.floralis.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.floralis.app.domain.insights.SeriesPoint

/** Horizontal bar list: label, bar, count. Good for frequencies. */
@Composable
fun HorizontalBars(items: List<Pair<String, Int>>, color: Color, modifier: Modifier = Modifier, max: Int = 8) {
    val shown = items.take(max)
    val top = (shown.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    Column(modifier.semantics { contentDescription = shown.joinToString { "${it.first} ${it.second}" } }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.forEach { (label, count) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.width(112.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                Canvas(Modifier.weight(1f).height(14.dp)) {
                    drawRoundRect(color.copy(alpha = .15f), size = size, cornerRadius = CornerRadius(7.dp.toPx()))
                    drawRoundRect(color, size = Size(size.width * count / top, size.height), cornerRadius = CornerRadius(7.dp.toPx()))
                }
                Text("$count", Modifier.padding(start = 8.dp).widthIn(min = 24.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Vertical column chart for a time series. */
@Composable
fun ColumnChart(points: List<SeriesPoint>, color: Color, modifier: Modifier = Modifier, unit: String = "") {
    if (points.isEmpty()) return
    val top = (points.maxOf { it.value }).coerceAtLeast(1f)
    val axis = MaterialTheme.colorScheme.outline.copy(alpha = .4f)
    Column(modifier.semantics { contentDescription = "Chart: " + points.joinToString { "${it.label} ${it.value.toInt()}$unit" } }) {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val gap = 6.dp.toPx()
            val w = ((size.width - gap * (points.size - 1)) / points.size).coerceAtLeast(4f)
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 2f)
            points.forEachIndexed { i, p ->
                val h = size.height * (p.value / top) * .92f
                drawRoundRect(color, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(6.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val step = (points.size / 5).coerceAtLeast(1)
            points.forEachIndexed { i, p -> if (i % step == 0) Text(p.label, style = MaterialTheme.typography.labelSmall) }
        }
        Text("max ${top.toInt()}$unit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Smooth-ish line chart with dots. */
@Composable
fun LineChart(points: List<SeriesPoint>, color: Color, modifier: Modifier = Modifier, unit: String = "") {
    if (points.size < 2) { ColumnChart(points, color, modifier, unit); return }
    val lo = points.minOf { it.value }; val hi = points.maxOf { it.value }
    val span = (hi - lo).coerceAtLeast(1f)
    val axis = MaterialTheme.colorScheme.outline.copy(alpha = .4f)
    Column(modifier.semantics { contentDescription = "Line chart: " + points.joinToString { "${it.label} ${it.value.toInt()}$unit" } }) {
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val pad = 12.dp.toPx()
            fun x(i: Int) = pad + (size.width - 2 * pad) * i / (points.size - 1)
            fun y(v: Float) = pad + (size.height - 2 * pad) * (1f - (v - lo) / span)
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 2f)
            val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(x(i), y(p.value)) else lineTo(x(i), y(p.value)) } }
            drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            points.forEachIndexed { i, p -> drawCircle(Color.White, 6.dp.toPx(), Offset(x(i), y(p.value))); drawCircle(color, 4.dp.toPx(), Offset(x(i), y(p.value))) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val step = (points.size / 5).coerceAtLeast(1)
            points.forEachIndexed { i, p -> if (i % step == 0) Text(p.label, style = MaterialTheme.typography.labelSmall) }
        }
        Text("range ${lo.toInt()}–${hi.toInt()}$unit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
