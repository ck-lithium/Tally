package io.github.cklithium.tally.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cklithium.tally.data.Catalog
import io.github.cklithium.tally.data.DayData
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.domain.DayBudget
import io.github.cklithium.tally.domain.FitStatus
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.PlannedCost
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.formatGrams
import io.github.cklithium.tally.domain.formatInt
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.domain.formatNumber
import io.github.cklithium.tally.domain.formatPortions
import io.github.cklithium.tally.domain.formatPortionsOf
import io.github.cklithium.tally.domain.formatQuarters
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

// -------------------------------------------------------------------------------------------------
// Day budget from a day's log and plan
// -------------------------------------------------------------------------------------------------

/** Live cost of every planned item of a day; ticked ones are marked (their kcal are in the log). */
fun plannedCosts(day: DayData, cat: Catalog): List<PlannedCost> {
    val ticked = day.log.mapNotNull { it.planItemId }.toSet()
    return day.plan.map { p ->
        PlannedCost(p.id, p.slot, cat.macrosFor(p.kind, p.refId, p.grams, p.portions) ?: Macros.ZERO, p.id in ticked)
    }
}

/** Eaten plus every plan not ticked yet: the day as planned. */
fun plannedDayTotal(day: DayData, cat: Catalog): Macros =
    MacroMath.sum(day.log.map { it.macros }) + MacroMath.sum(plannedCosts(day, cat).filter { !it.ticked }.map { it.macros })

/** What is available for [slot] of [day] when logging or planning there (and swapping [swappingId]). */
fun dayBudgetFor(day: DayData, cat: Catalog, s: AppSettings, slot: Slot, mode: AddMode, swappingId: String? = null): DayBudget =
    MacroMath.dayBudget(
        target = s.effectiveTargets,
        eaten = MacroMath.sum(day.log.map { it.macros }),
        plans = plannedCosts(day, cat),
        tolerance = s.tolerance,
        reservePlans = s.reservePlans,
        excludeId = swappingId,
        planningSlot = if (mode == AddMode.PLAN) slot else null,
    )

// -------------------------------------------------------------------------------------------------
// One candidate in the add sheet or plan picker
// -------------------------------------------------------------------------------------------------

data class Candidate(
    val kind: Kind,
    val refId: String,
    val name: String,
    val amount: Amount,
    val cost: Macros,
    val status: FitStatus,
    /** Amount that would fit, for Over items. */
    val hint: Amount?,
    val highProtein: Boolean,
    val density: Double,
    /** Recent or frequent: one tap adds it with its last amount. */
    val familiar: Boolean,
    val boxesLeft: Double?,
    /** "1 of 3 portions" for batch recipes. */
    val amountText: String,
)

/** Cost, status and hint of [amount] of a food or recipe against [budget]. Null if it no longer exists. */
fun Catalog.candidate(kind: Kind, refId: String, amount: Amount, budget: DayBudget?, familiar: Boolean = false, boxesLeft: Double? = null): Candidate? {
    val name = nameOf(kind, refId) ?: return null
    val cost = macrosFor(kind, refId, amount.grams, amount.portions) ?: return null
    val status = budget?.status(cost.kcal) ?: FitStatus.FITS
    return Candidate(
        kind = kind, refId = refId, name = name, amount = amount, cost = cost, status = status,
        hint = if (status == FitStatus.OVER && budget != null) hintFor(kind, refId, amount, budget.availableKcal) else null,
        highProtein = MacroMath.isHighProtein(cost), density = MacroMath.proteinPer100kcal(cost),
        familiar = familiar, boxesLeft = boxesLeft, amountText = amountLabel(kind, refId, amount),
    )
}

/** "1 of 3 portions" for batch recipes, else "150 g", "1 portion", "1 egg · 50 g". */
fun Catalog.amountLabel(kind: Kind, refId: String, amount: Amount): String {
    val r = if (kind == Kind.RECIPE) recipes[refId] else null
    return if (r != null && isBatch(r) && amount.portions != null) formatPortionsOf(amount.portions, r.portions)
    else Catalog.amountText(amount.grams, amount.portions, foods[refId])
}

/** The largest smaller amount that would Fit: ¼-portion steps (≥ ½) for portions, 10 g steps for grams. */
fun Catalog.hintFor(kind: Kind, refId: String, amount: Amount, availableKcal: Double): Amount? = when {
    amount.portions != null -> recipes[refId]?.let { r ->
        MacroMath.portionHint(perPortion(r).kcal, amount.portions, availableKcal)?.let { Amount(portions = it) }
    }
    amount.grams != null -> kcalPerGram(kind, refId)?.let { k -> MacroMath.gramsHint(k, amount.grams, availableKcal)?.let { Amount(grams = it) } }
    else -> null
}

fun hintText(hint: Amount): String =
    if (hint.portions != null) "${formatPortions(hint.portions)} fits" else "fits at ${formatNumber(hint.grams ?: 0.0, 0)} g"

fun hintChipText(hint: Amount): String =
    if (hint.portions != null) formatPortions(hint.portions) else "${formatNumber(hint.grams ?: 0.0, 0)} g"

/** "650 kcal · 60 g P" */
fun costText(m: Macros): String = "${formatKcal(m.kcal)} kcal · ${formatGrams(m.protein)} g P"

/** kcal over for labels such as "+180 kcal" and "leaves −60": rounded to 10 like every kcal shown, never "0". */
private fun overKcal(x: Double): String = formatInt(maxOf(10, MacroMath.roundKcal(abs(x))))

/** Spoken status: "Fits, leaves 70 kcal", "Tight, 60 kcal over", "Over budget by 180 kcal". */
fun statusDescription(status: FitStatus, cost: Double, available: Double): String {
    val left = available - cost
    return when (status) {
        FitStatus.FITS -> "Fits, leaves ${formatKcal(left)} kcal"
        FitStatus.TIGHT -> "Tight, ${overKcal(left)} kcal over"
        FitStatus.OVER -> "Over budget by ${overKcal(left)} kcal"
    }
}

// -------------------------------------------------------------------------------------------------
// Visuals
// -------------------------------------------------------------------------------------------------

/** Opacity of the content of a row that does not fit (a "semi-shadow"). */
const val OVER_ALPHA = 0.4f

/** Amber for "Tight": Material 3 has no warning role, so a fixed pair that reads in light and dark. */
@Composable
fun tightColors(): Pair<Color, Color> =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFF4A3800) to Color(0xFFFFDF9E)
    else Color(0xFFFFE08A) to Color(0xFF4A3500)

/** Small rounded label; colour always comes with words. */
@Composable
fun BudgetLabel(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        modifier = modifier.background(container, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** "leaves −60" (Tight, amber) or "+180 kcal" (Over, muted error container). Nothing for Fits. */
@Composable
fun StatusLabel(status: FitStatus, cost: Double, available: Double, modifier: Modifier = Modifier) {
    when (status) {
        FitStatus.FITS -> Unit
        FitStatus.TIGHT -> {
            val (bg, fg) = tightColors()
            BudgetLabel("leaves −${overKcal(cost - available)}", bg, fg, modifier)
        }
        FitStatus.OVER -> BudgetLabel(
            "+${overKcal(cost - available)} kcal",
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onErrorContainer,
            modifier,
        )
    }
}

/**
 * "Lunch · 720 kcal available · 54 g protein to go", and below it, when plans are reserved,
 * "2,300 target − 980 eaten − 600 planned for dinner". Tapping toggles the second line.
 */
@Composable
fun BudgetStrip(slotTitle: String, budget: DayBudget, slotName: (Slot) -> String, modifier: Modifier = Modifier) {
    var details by remember(budget.reserved.kcal > 0) { mutableStateOf(budget.reserved.kcal > 0) }
    val avail = budget.availableKcal
    val head = if (avail >= 0) "$slotTitle · ${formatKcal(avail)} kcal available" else "$slotTitle · ${formatKcal(-avail)} kcal over"
    val protein = "${formatGrams(budget.proteinToGo)} g protein to go"
    val breakdown = buildString {
        append("${formatKcal(budget.target.kcal)} target − ${formatKcal(budget.eaten.kcal)} eaten")
        if (budget.reserved.kcal > 0) {
            append(" − ${formatKcal(budget.reserved.kcal)} planned for ")
            append(joinNames(budget.reservedSlots.map { slotName(it).lowercase() }))
        }
    }
    Column(
        modifier.fillMaxWidth()
            .clickable(onClickLabel = if (details) "Hide breakdown" else "Show breakdown") { details = !details }
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$head, $protein" + if (details) ". $breakdown" else "" },
    ) {
        Text("$head · $protein", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        if (details) Text(breakdown, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "a", "a and b", "a, b and c". */
fun joinNames(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names[0]
    else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
}

/** "Planned + eaten: 2,410 / 2,300 kcal · 176 / 180 g protein" with a thin bar. */
@Composable
fun PlannedDayBar(day: Macros, target: Macros, tolerance: Double, modifier: Modifier = Modifier) {
    val over = day.kcal > target.kcal + tolerance
    val text = "Planned + eaten: ${formatKcal(day.kcal)} / ${formatKcal(target.kcal)} kcal · ${formatGrams(day.protein)} / ${formatGrams(target.protein)} g protein"
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = text + if (over) ", over target" else "" }) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        ThinBar(MacroMath.share(day.kcal, target.kcal), over)
    }
}

@Composable
private fun ThinBar(share: Double, over: Boolean) {
    LinearProgressIndicator(
        progress = { share.toFloat().coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(4.dp),
        // Calm: over is said in words; the bar only changes to the tertiary colour, never an alarm red.
        color = if (over) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/**
 * Amount-row impact preview: "Day after adding: 2,180 / 2,300 kcal" with a thin bar, "Protein after:
 * 152 / 180 g", the status in words and, for Over items, a one-tap smaller amount.
 */
@Composable
fun ImpactPreview(budget: DayBudget, cost: Macros, status: FitStatus, hint: Amount?, onHint: (Amount) -> Unit, modifier: Modifier = Modifier) {
    val after = budget.after(cost)
    val kcalText = "Day after adding: ${formatKcal(after.kcal)} / ${formatKcal(budget.target.kcal)} kcal"
    val proteinText = "Protein after: ${formatGrams(after.protein)} / ${formatGrams(budget.target.protein)} g"
    val statusText = statusDescription(status, cost.kcal, budget.availableKcal)
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "$kcalText. $proteinText. $statusText"; stateDescription = statusText }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(kcalText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                StatusLabel(status, cost.kcal, budget.availableKcal)
            }
            Spacer(Modifier.height(4.dp))
            ThinBar(MacroMath.share(after.kcal, budget.target.kcal), status == FitStatus.OVER)
            Spacer(Modifier.height(4.dp))
            Text(proteinText, style = MaterialTheme.typography.bodyMedium)
        }
        if (hint != null) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Smaller amount that fits:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
                androidx.compose.material3.AssistChip(
                    onClick = { onHint(hint) },
                    label = { Text(hintChipText(hint)) },
                    modifier = Modifier.semantics { contentDescription = "Set amount to ${hintChipText(hint)}, which fits" },
                )
            }
        }
    }
}

/** "2 boxes left", "1½ boxes left". */
fun boxesText(left: Double): String = "${formatQuarters(left)} ${if (left <= 1.0) "box" else "boxes"} left"

/** "Also planned 2 batch boxes on Tue and Wed" */
fun boxesPlannedText(boxes: List<PlanItem>): String {
    val days = boxes.map { LocalDate.parse(it.date) }.distinct().sorted().map { it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK) }
    return "Also planned ${boxes.size} batch ${if (boxes.size == 1) "box" else "boxes"} on ${joinNames(days)}"
}
