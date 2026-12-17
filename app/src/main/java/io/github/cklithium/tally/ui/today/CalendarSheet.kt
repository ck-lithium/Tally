package io.github.cklithium.tally.ui.today

import io.github.cklithium.tally.ui.components.sheetWindowInsets
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Month calendar: filled dot = food logged, ring = meals planned only, warning = plan over target, today highlighted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSheet(
    selected: LocalDate,
    marks: MonthMarks,
    onMonth: (Long) -> Unit,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val month = marks.month
    val today = LocalDate.now()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        contentWindowInsets = { sheetWindowInsets() },
    ) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMonth(-1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous month") }
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onMonth(1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next month") }
            }
            Row(Modifier.fillMaxWidth()) {
                DayOfWeek.entries.forEach {
                    Text(
                        it.getDisplayName(TextStyle.NARROW, Locale.UK),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val first = month.atDay(1)
            val offset = first.dayOfWeek.value - 1
            val cells = offset + month.lengthOfMonth()
            val rows = (cells + 6) / 7
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth()) {
                    for (col in 0 until 7) {
                        val dayNum = r * 7 + col - offset + 1
                        if (dayNum < 1 || dayNum > month.lengthOfMonth()) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val d = month.atDay(dayNum)
                            DayCell(
                                d, isToday = d == today, isSelected = d == selected,
                                logged = d in marks.logged, planned = d in marks.planned, over = d in marks.over,
                                onClick = { onPick(d) }, modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                Text(" Food logged", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.size(16.dp))
                Box(Modifier.size(8.dp).border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape))
                Text(" Planned", style = MaterialTheme.typography.bodySmall)
                if (marks.over.isNotEmpty()) {
                    Spacer(Modifier.size(16.dp))
                    Icon(Icons.Outlined.WarningAmber, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.error)
                    Text(" Over", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onPick(today) }) { Text("Today") }
            }
        }
    }
}

@Composable
private fun DayCell(d: LocalDate, isToday: Boolean, isSelected: Boolean, logged: Boolean, planned: Boolean, over: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val desc = buildString {
        append(d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)))
        if (isToday) append(", today")
        if (logged) append(", food logged") else if (planned) append(", meals planned")
        if (over) append(", Plan over target")
    }
    Column(
        modifier.aspectRatio(1f).clickable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = desc },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(36.dp)
                .then(if (isToday) Modifier.background(cs.primaryContainer, CircleShape) else Modifier)
                .then(if (isSelected) Modifier.border(2.dp, cs.primary, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${d.dayOfMonth}",
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = if (isToday) cs.onPrimaryContainer else cs.onSurface,
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                logged -> Box(Modifier.size(6.dp).background(cs.primary, CircleShape))
                planned -> Box(Modifier.size(6.dp).border(1.5.dp, cs.primary, CircleShape))
                else -> Spacer(Modifier.size(6.dp))
            }
            if (over) {
                Spacer(Modifier.width(2.dp))
                Icon(Icons.Outlined.WarningAmber, null, Modifier.size(9.dp), tint = cs.error)
            }
        }
    }
}
