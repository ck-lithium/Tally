package io.github.cklithium.tally.ui.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.domain.DayPlanner
import io.github.cklithium.tally.domain.formatGrams
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.ui.components.joinNames
import io.github.cklithium.tally.ui.components.sheetWindowInsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

private val previewDay = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

/** Calm notice when planned + eaten is over target + tolerance. */
@Composable
fun OverBanner(overBy: Double, onFix: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Plan is ${formatKcal(overBy)} kcal over",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
            )
            TextButton(onClick = onFix, modifier = Modifier.heightIn(min = 48.dp)) { Text("Fix it") }
        }
    }
}

/** Up to three one-change fixes, each applied with one tap (Undo in the snackbar). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixSheet(overBy: Double?, fixes: List<FixOption>, onApply: (FixOption) -> Unit, onSuggest: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), contentWindowInsets = { sheetWindowInsets() }) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                overBy?.let { "Plan is ${formatKcal(it)} kcal over" } ?: "Plan fits",
                style = MaterialTheme.typography.titleMedium,
            )
            if (fixes.isEmpty()) {
                Text(
                    "No single change brings this day back within range. A suggested day can rebalance it; meals you ate and pinned meals stay.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = onSuggest, modifier = Modifier.heightIn(min = 48.dp)) { Text("Suggest a day") }
            } else {
                Text("One change, tap to apply:", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                fixes.forEach { f ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Apply") { onApply(f) },
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(f.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                f.detail + if (!f.fix.proteinOk) " · protein below target" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                TextButton(onClick = onSuggest, modifier = Modifier.heightIn(min = 48.dp)) { Text("Suggest a whole day instead") }
            }
        }
    }
}

/** "Suggest a day": three balanced days at a time; nothing is planned until one is tapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuggestSheet(
    replan: Boolean,
    load: suspend () -> Suggestions,
    onApply: (SuggestedDay, List<PlanItem>) -> Unit,
    onDismiss: () -> Unit,
) {
    var result by remember { mutableStateOf<Suggestions?>(null) }
    var page by remember { mutableIntStateOf(0) }
    LaunchedEffect(replan) { result = withContext(Dispatchers.Default) { load() } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), contentWindowInsets = { sheetWindowInsets() }) {
        Column(
            Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (replan) "Replan this day" else "Suggest a day", style = MaterialTheme.typography.titleMedium)
            val r = result
            when {
                r == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Putting days together…")
                }
                r.filled.isEmpty() -> Text(
                    if (replan) "Every meal slot already has food you ate or a pinned meal." else "Every meal slot already has something. Use Replan this day to change the plan.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                r.days.isEmpty() -> Text(
                    "No combination of your recipes comes near this day's targets. " +
                        "Tag more recipes breakfast, lunch, dinner, snack or dessert, or unpin a meal.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                else -> {
                    Text(
                        (if (r.days.first().miss.isEmpty()) "" else "Nothing lands this day within range with enough protein. These days come closest. ") +
                            (if (replan) "Keeps what you ate and pinned meals. " else "Keeps what you ate and planned. ") +
                            (if (r.laterBoxes.isEmpty()) "" else "Boxes of a replaced batch on later days go too. ") +
                            "Tap a day to plan it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DayPlanner.page(r.days.map { it.suggestion }, page).forEach { sug ->
                        val day = r.days.first { it.suggestion == sug }
                        SuggestionCard(day) { onApply(day, r.replaced + r.laterBoxes) }
                    }
                    if (r.days.size > 3) {
                        val pages = (r.days.size + 2) / 3
                        OutlinedButton(onClick = { page++ }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Outlined.Shuffle, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Shuffle (${page % pages + 1} of $pages)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionCard(day: SuggestedDay, onClick: () -> Unit) {
    val total = day.suggestion.total
    val totals = "${formatKcal(total.kcal)} kcal · ${formatGrams(total.protein)} g protein for the day"
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Plan this day", onClick = onClick),
    ) {
        Column(Modifier.padding(16.dp).semantics(mergeDescendants = true) {}) {
            day.lines.forEach { (slot, meal) ->
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text(slot, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(88.dp))
                    Text(meal, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text(totals, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
            if (day.miss.isNotEmpty()) {
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WarningAmber, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text(day.miss, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Mon–Sun with each day's planned kcal and protein after applying a template; Over days flagged. */
@Composable
fun TemplatePreviewDialog(preview: TemplatePreview, onApply: () -> Unit, onDismiss: () -> Unit) {
    val overDays = preview.days.filter { it.over }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Apply ${preview.name}?") },
        text = {
            Column {
                preview.days.forEach { d ->
                    val label = "${d.date.format(previewDay)}: ${formatKcal(d.total.kcal)} kcal, ${formatGrams(d.total.protein)} g protein" +
                        if (d.over) ", plan over target" else ""
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 36.dp).semantics(mergeDescendants = true) { contentDescription = label },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(d.date.format(previewDay), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
                        Text(
                            "${formatKcal(d.total.kcal)} kcal · ${formatGrams(d.total.protein)} g P",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (d.over) {
                            Icon(Icons.Outlined.WarningAmber, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                            Text(" Over", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (overDays.isNotEmpty()) {
                    Text(
                        "${joinNames(overDays.map { it.date.format(DateTimeFormatter.ofPattern("EEEE", Locale.UK)) })} would be over target. " +
                            "You can apply anyway and use Fix it on those days.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onApply) { Text(if (overDays.isEmpty()) "Apply" else "Apply anyway") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
