package io.github.cklithium.tally.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cklithium.tally.AppContainer
import io.github.cklithium.tally.TallyApplication
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.formatGrams
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.domain.parseDecimal

/** ViewModel built from the app's [AppContainer] (manual DI). */
@Composable
inline fun <reified VM : ViewModel> tallyViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val container = (LocalContext.current.applicationContext as TallyApplication).container
    return viewModel(key = key) { create(container) }
}

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as TallyApplication).container

/** "180 kcal · P 34 · C 0 · F 4" */
fun macroLine(m: Macros, withKcal: Boolean = true): String =
    (if (withKcal) "${formatKcal(m.kcal)} kcal · " else "") +
        "P ${formatGrams(m.protein)} · C ${formatGrams(m.carbs)} · F ${formatGrams(m.fat)}"

/** One labelled bar: "Protein   95 / 180 g". Over target is said in words, not only by colour. */
@Composable
fun MacroBar(
    label: String,
    value: Double,
    target: Double,
    modifier: Modifier = Modifier,
    unit: String = "g",
    emphasised: Boolean = false,
    thickness: Dp = if (emphasised) 8.dp else 5.dp,
) {
    val fraction = if (target > 0) (value / target).toFloat() else 0f
    val over = value > target && target > 0
    val valueText = if (unit == "kcal") formatKcal(value) else formatGrams(value)
    val targetText = if (unit == "kcal") formatKcal(target) else formatGrams(target)
    Column(
        modifier.semantics(mergeDescendants = true) {
            contentDescription = "$label $valueText of $targetText $unit" + if (over) ", over target" else ""
        }
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(
                label,
                style = if (emphasised) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                fontWeight = if (emphasised) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
            )
            Text(
                "$valueText / $targetText $unit" + if (over) " · over" else "",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (emphasised) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(thickness),
            // Calm: going over a macro target is stated in words, never in alarm colours (only kcal left turns red).
            color = if (emphasised) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

/** Small "share of daily target" bar used on recipes: "kcal 28 %". */
@Composable
fun ShareBar(label: String, value: Double, target: Double, modifier: Modifier = Modifier) {
    val share = if (target > 0) value / target else 0.0
    val pct = (share * 100).toInt()
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = "$label $pct percent of daily target" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
        LinearProgressIndicator(
            progress = { share.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f).height(4.dp),
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        Text("$pct %", style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
    }
}

/** Empty state with exactly one clear action. */
@Composable
fun EmptyState(icon: ImageVector, title: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier, text: String? = null) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (text != null) {
            Spacer(Modifier.height(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = onAction, modifier = Modifier.height(48.dp)) { Text(action) }
        }
    }
}

/** Decimal input that accepts comma or point. */
@Composable
fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    decimals: Boolean = true,
    isError: Boolean = value.isNotEmpty() && parseDecimal(value) == null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onValueChange(v.filter { it.isDigit() || (decimals && (it == ',' || it == '.')) }) },
        label = { Text(label) },
        suffix = suffix?.let { { Text(it) } },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimals) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}

fun Double?.toFieldText(): String = when {
    this == null -> ""
    this == Math.floor(this) && !this.isInfinite() -> this.toLong().toString()
    else -> io.github.cklithium.tally.domain.formatNumber(this, 2)
}

/** Shows an Undo snackbar for 5 s instead of asking for confirmation. */
suspend fun undo(snackbar: androidx.compose.material3.SnackbarHostState, text: String, onUndo: suspend () -> Unit) = kotlinx.coroutines.coroutineScope {
    snackbar.currentSnackbarData?.dismiss()
    val timer = launch {
        kotlinx.coroutines.delay(5_000)
        snackbar.currentSnackbarData?.dismiss()
    }
    val r = snackbar.showSnackbar(text, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
    timer.cancel()
    if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) onUndo()
}

/** Insets for every bottom sheet: content stays above the navigation bar and the keyboard. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun sheetWindowInsets(): androidx.compose.foundation.layout.WindowInsets =
    androidx.compose.material3.BottomSheetDefaults.modalWindowInsets
        .union(androidx.compose.foundation.layout.WindowInsets.navigationBars)
        .union(androidx.compose.foundation.layout.WindowInsets.ime)
