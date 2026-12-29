package com.floralis.app.presentation.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floralis.app.ui.theme.FloralisAppTheme

/** Everything one calendar day needs to draw itself, so the layout can be previewed and tested on its own. */
data class DayCellStyle(
    val day: Int,
    val fill: Color = Color.Transparent,
    val darkFill: Boolean = false,
    val isToday: Boolean = false,
    /** Outline colour for a period day whose flow was recorded as "none". */
    val outline: Color? = null,
    val mood: String = "",
    /** Small dots under the emoji (weigh-in, symptoms, fertile, safe). */
    val dots: List<Color> = emptyList(),
    /** A white ring dot: a period day whose flow isn't recorded yet. */
    val openRing: Boolean = false,
    /** Colour of the phase bar at the bottom of the cell; null before the first logged period. */
    val phaseBar: Color? = null,
)

/** Fixed height of a calendar cell; the cell's content must fit inside it (see [DayCell]). */
val CalendarCellHeight = 66.dp

@Composable
fun DayCell(s: DayCellStyle, onClick: () -> Unit) {
    val fg = if (s.darkFill) Color.White else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(s.fill)
            .clickable(onClick = onClick)
            .then(
                when {
                    s.isToday -> Modifier.border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), RoundedCornerShape(14.dp))
                    s.outline != null -> Modifier.border(BorderStroke(2.dp, s.outline), RoundedCornerShape(14.dp))
                    else -> Modifier
                },
            )
            .padding(top = 3.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${s.day}", color = fg, fontWeight = if (s.isToday) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp, lineHeight = 16.sp)
        // The emoji and dots take the space between the number and the phase bar, so the bar is always visible.
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (s.mood.isNotEmpty()) Text(s.mood, fontSize = 12.sp, lineHeight = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
                    s.dots.forEach { Box(Modifier.size(5.dp).clip(CircleShape).background(it)) }
                    if (s.openRing) Box(Modifier.size(5.dp).border(1.dp, Color.White, CircleShape))
                }
            }
        }
        Box(Modifier.fillMaxWidth(.7f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(s.phaseBar ?: Color.Transparent))
    }
}

@Preview(widthDp = 360, heightDp = 160, showBackground = true)
@Composable
private fun DayCellPreview() {
    FloralisAppTheme {
        Row(Modifier.padding(8.dp).height(CalendarCellHeight)) {
            val pink = Color(0xFFC2506E)
            listOf(
                DayCellStyle(8, phaseBar = Color(0xFFE8A0B8)),
                DayCellStyle(9, phaseBar = Color(0xFFE8A0B8), mood = "😊", dots = listOf(Color(0xFFE8943A))),
                DayCellStyle(22, fill = pink, darkFill = true, phaseBar = Color.White, openRing = true),
                DayCellStyle(29, isToday = true, phaseBar = Color(0xFFC9B3E8), dots = listOf(Color(0xFF4FA36B))),
            ).forEach { Box(Modifier.weight(1f).fillMaxHeight().padding(2.dp)) { DayCell(it) {} } }
        }
    }
}
