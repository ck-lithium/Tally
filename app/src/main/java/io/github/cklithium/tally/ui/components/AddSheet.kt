package io.github.cklithium.tally.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cklithium.tally.data.Catalog
import io.github.cklithium.tally.domain.DayBudget
import io.github.cklithium.tally.domain.FitStatus
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Search
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.domain.formatNumber
import io.github.cklithium.tally.domain.parseDecimal
import io.github.cklithium.tally.domain.slotsForTags

/** An amount: grams for foods (and recipes by weight), portions for recipes. */
data class Amount(val grams: Double? = null, val portions: Double? = null)

/** A food or recipe the user logged before, with the amount used last time. */
data class RecentItem(val kind: Kind, val refId: String, val name: String, val amount: Amount, val kcal: Double)

enum class AddMode { LOG, PLAN }

/**
 * Default amount: the last-used amount, else the food's first unit, else 100 g; recipes 1 portion.
 * Batch recipes are always counted in portions: the last-used portion count, else 1 (never the batch).
 */
fun defaultAmount(catalog: Catalog, kind: Kind, refId: String, last: Amount?): Amount = when {
    catalog.isBatchRecipe(kind, refId) -> Amount(portions = last?.portions ?: 1.0)
    last != null -> last
    kind == Kind.RECIPE -> Amount(portions = 1.0)
    else -> Amount(grams = catalog.foods[refId]?.units?.firstOrNull()?.grams ?: 100.0)
}

/** "Fits my day" inputs for the add sheet and plan picker. */
class Guidance(
    /** What is available for a slot of the day being added to or planned. */
    val budgetFor: (Slot) -> DayBudget,
    /** Dim items that don't fit (Settings). */
    val dim: Boolean,
    /** "Fits only" filter, remembered between uses. */
    val fitsOnly: Boolean,
    val onFitsOnly: (Boolean) -> Unit,
    /** Cooked batch boxes left per recipe id. */
    val boxesLeft: Map<String, Double> = emptyMap(),
    /** Eaten plus pending plans, shown at the top of plan mode. */
    val plannedDay: Macros? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(
    mode: AddMode,
    initialSlot: Slot,
    slotName: (Slot) -> String,
    catalog: Catalog,
    recent: List<RecentItem>,
    frequent: List<RecentItem>,
    lastAmount: (String) -> Amount?,
    guidance: Guidance,
    onAdd: (slot: Slot, kind: Kind, refId: String, amount: Amount) -> Unit,
    onQuickAdd: ((slot: Slot, label: String, macros: Macros) -> Unit)?,
    onDismiss: () -> Unit,
    /** Set when replacing a planned item: the sheet closes after one pick. */
    swapping: String? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var slot by rememberSaveable { mutableStateOf(initialSlot) }
    var query by remember { mutableStateOf(TextFieldValue("")) }
    var selected by remember { mutableStateOf<Pair<Kind, String>?>(null) }
    var lastAdded by remember { mutableStateOf<String?>(null) }
    var showQuickAdd by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val recentIds = remember(recent) { recent.map { it.refId }.toSet() }
    val results = remember(query.text, catalog) { Search.rank(catalog.searchables, query.text, recentIds) }
    val budget = guidance.budgetFor(slot)

    fun keep(c: Candidate) = !guidance.fitsOnly || c.status != FitStatus.OVER

    // Before typing: recent, frequent and the recipes for this slot, Fits first.
    val browse = remember(slot, recent, frequent, catalog, budget, guidance.boxesLeft) {
        val familiar = (recent + frequent).mapNotNull { r ->
            catalog.candidate(r.kind, r.refId, r.amount, budget, familiar = true, boxesLeft = guidance.boxesLeft[r.refId])
        }
        val seen = familiar.map { it.refId }.toSet()
        val forSlot = catalog.recipes.values
            .filter { it.id !in seen && (slot in slotsForTags(it.tags, slotName) || (slot == Slot.LUNCH && guidance.boxesLeft.containsKey(it.id))) }
            .sortedBy { it.name.lowercase() }
            .mapNotNull { r ->
                catalog.candidate(Kind.RECIPE, r.id, defaultAmount(catalog, Kind.RECIPE, r.id, lastAmount(r.id)), budget, boxesLeft = guidance.boxesLeft[r.id])
            }
        MacroMath.browseOrder(
            familiar + forSlot,
            status = { it.status },
            familiar = { it.familiar },
            density = { it.density },
            boxesFirst = { slot == Slot.LUNCH && it.boxesLeft != null },
        )
    }
    // While typing: search relevance stays the order; status only changes the styling.
    val searched = remember(results, budget, guidance.boxesLeft) {
        results.mapNotNull { r ->
            catalog.candidate(r.kind, r.id, defaultAmount(catalog, r.kind, r.id, lastAmount(r.id)), budget, familiar = r.id in recentIds, boxesLeft = guidance.boxesLeft[r.id])
        }
    }

    fun add(kind: Kind, refId: String, amount: Amount) {
        onAdd(slot, kind, refId, amount)
        if (swapping != null) { onDismiss(); return }
        val name = catalog.nameOf(kind, refId) ?: ""
        lastAdded = "$name · ${Catalog.amountText(amount.grams, amount.portions)}"
        selected = null
        query = TextFieldValue("")
    }

    LaunchedEffect(selected) {
        if (selected == null) runCatching { searchFocus.requestFocus() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, contentWindowInsets = { sheetWindowInsets() }) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 16.dp)) {
            Text(
                when {
                    swapping != null -> "Swap $swapping"
                    mode == AddMode.LOG -> "Add food"
                    else -> "Plan a meal"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (mode == AddMode.PLAN && guidance.plannedDay != null) {
                PlannedDayBar(guidance.plannedDay, budget.target, budget.tolerance, Modifier.padding(top = 4.dp))
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Slot.entries.forEach { s ->
                    FilterChip(
                        selected = slot == s,
                        onClick = { slot = s },
                        label = { Text(slotName(s)) },
                        leadingIcon = if (slot == s) ({ Icon(Icons.Outlined.Check, null, Modifier.size(18.dp)) }) else null,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            val sel = selected
            if (sel == null) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; lastAdded = null },
                    placeholder = { Text(if (mode == AddMode.LOG) "Search foods and recipes" else "Search recipes and foods") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (query.text.isNotEmpty()) ({
                        IconButton(onClick = { query = TextFieldValue("") }) { Icon(Icons.Outlined.Close, "Clear search") }
                    }) else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { searched.firstOrNull(::keep)?.let { selected = it.kind to it.refId } }),
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BudgetStrip(slotName(slot), budget, slotName, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = guidance.fitsOnly,
                        onClick = { guidance.onFitsOnly(!guidance.fitsOnly) },
                        label = { Text("Fits only") },
                        leadingIcon = if (guidance.fitsOnly) ({ Icon(Icons.Outlined.Check, null, Modifier.size(18.dp)) }) else null,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                lastAdded?.let {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Added $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    if (query.text.isBlank()) {
                        val shown = browse.filter(::keep)
                        if (shown.isNotEmpty()) item { ListHeader("For ${slotName(slot).lowercase()}") }
                        items(shown, key = { "b" + it.kind.name + it.refId }) { c ->
                            CandidateRow(
                                c, budget.availableKcal, guidance.dim,
                                onClick = { if (c.familiar) add(c.kind, c.refId, c.amount) else selected = c.kind to c.refId },
                                onChoose = if (c.familiar) ({ selected = c.kind to c.refId }) else null,
                            )
                        }
                        if (browse.isEmpty()) {
                            item {
                                Text(
                                    "Type to search. Foods you log show up here for one-tap adding.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 24.dp),
                                )
                            }
                        } else if (shown.isEmpty()) {
                            item { HiddenNote(browse.size) { guidance.onFitsOnly(false) } }
                        }
                    } else {
                        val shown = searched.filter(::keep)
                        if (searched.isEmpty()) item {
                            Text(
                                "Nothing found for “${query.text}”. Add it in Foods, or use Quick add.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        } else if (shown.isEmpty()) {
                            item { HiddenNote(searched.size) { guidance.onFitsOnly(false) } }
                        }
                        items(shown, key = { "s" + it.kind.name + it.refId }) { c ->
                            CandidateRow(c, budget.availableKcal, guidance.dim, onClick = { selected = c.kind to c.refId }, onChoose = null)
                        }
                    }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onQuickAdd != null) {
                        TextButton(onClick = { showQuickAdd = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Outlined.Bolt, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Quick add")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (swapping != null) "Cancel" else "Done") }
                }
            } else {
                AmountPanel(
                    catalog = catalog,
                    kind = sel.first,
                    refId = sel.second,
                    initial = defaultAmount(catalog, sel.first, sel.second, lastAmount(sel.second)),
                    addLabel = when {
                        swapping != null -> "Swap"
                        mode == AddMode.LOG -> "Add"
                        else -> "Add to plan"
                    },
                    onBack = { selected = null },
                    onAdd = { add(sel.first, sel.second, it) },
                    onDone = if (swapping != null) null else ({ amount -> onAdd(slot, sel.first, sel.second, amount); onDismiss() }),
                    budget = budget,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showQuickAdd && onQuickAdd != null) {
        QuickAddDialog(
            onDismiss = { showQuickAdd = false },
            onAdd = { label, macros ->
                onQuickAdd(slot, label, macros)
                lastAdded = "$label · ${formatKcal(macros.kcal)} kcal"
                showQuickAdd = false
            },
        )
    }
}

@Composable
private fun ListHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun HiddenNote(count: Int, onShowAll: () -> Unit) {
    Column(Modifier.padding(vertical = 16.dp)) {
        Text(
            "Nothing here fits what is left of the day. ${if (count == 1) "1 item is" else "$count items are"} hidden by Fits only.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onShowAll, modifier = Modifier.heightIn(min = 48.dp)) { Text("Show all") }
    }
}

/**
 * One food or recipe with its cost for the default amount. Tight items get an amber "leaves −60";
 * Over items are dimmed to ~40 % with a "+180 kcal" label and, when there is one, a smaller amount
 * that fits. Every row stays tappable.
 */
@Composable
private fun CandidateRow(c: Candidate, availableKcal: Double, dim: Boolean, onClick: () -> Unit, onChoose: (() -> Unit)?) {
    val faded = if (dim && c.status == FitStatus.OVER) Modifier.alpha(OVER_ALPHA) else Modifier
    val details = listOfNotNull(
        c.amountText,
        "High protein".takeIf { c.highProtein },
        c.boxesLeft?.let(::boxesText),
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(onClickLabel = if (c.familiar) "Add ${c.name}" else "Choose amount", onClick = onClick)
            .semantics { stateDescription = statusDescription(c.status, c.cost.kcal, availableKcal) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(26.dp).then(faded)) {
            when {
                c.kind == Kind.RECIPE -> Icon(Icons.AutoMirrored.Outlined.MenuBook, "Recipe", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                c.familiar -> Icon(Icons.Outlined.History, "Recent", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = faded)
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = faded)
            c.hint?.let { Text(hintText(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface) }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(costText(c.cost), style = MaterialTheme.typography.bodyMedium, modifier = faded)
            if (c.status != FitStatus.FITS) StatusLabel(c.status, c.cost.kcal, availableKcal, Modifier.padding(top = 2.dp))
        }
        if (onChoose != null) IconButton(onClick = onChoose) { Icon(Icons.Outlined.Tune, "Choose amount for ${c.name}") }
    }
}

/** Amount row: grams or portions field, quick chips, live kcal/P/C/F and Add / Done. */
@Composable
fun AmountPanel(
    catalog: Catalog,
    kind: Kind,
    refId: String,
    initial: Amount,
    addLabel: String,
    onBack: (() -> Unit)?,
    onAdd: (Amount) -> Unit,
    onDone: ((Amount) -> Unit)?,
    modifier: Modifier = Modifier,
    /** When set, the panel previews the day after adding and offers a smaller amount that fits. */
    budget: DayBudget? = null,
) {
    val recipe = if (kind == Kind.RECIPE) catalog.recipes[refId] else null
    val food = if (kind == Kind.FOOD) catalog.foods[refId] else null
    val batch = recipe != null && catalog.isBatch(recipe)
    // Batch recipes are counted in portions, never by weight (an older entry logged by weight can still be edited as such).
    val canUseGrams = kind == Kind.FOOD || (recipe?.cookedWeightG != null && (!batch || initial.grams != null))
    var byGrams by remember(refId) { mutableStateOf(kind == Kind.FOOD || (initial.portions == null && canUseGrams)) }
    val startText = formatNumber((if (byGrams) initial.grams else initial.portions) ?: if (byGrams) 100.0 else 1.0, 2)
    var field by remember(refId, byGrams) { mutableStateOf(TextFieldValue(startText, TextRange(0, startText.length))) }
    val focus = remember { FocusRequester() }
    val value = parseDecimal(field.text)
    val amount = when {
        value == null || value <= 0 -> null
        byGrams -> Amount(grams = value)
        else -> Amount(portions = value)
    }
    val macros = amount?.let { catalog.macrosFor(kind, refId, it.grams, it.portions) }
    val status = if (budget != null && macros != null) budget.status(macros.kcal) else null
    val hint = if (budget != null && amount != null && status == FitStatus.OVER) catalog.hintFor(kind, refId, amount, budget.availableKcal) else null

    LaunchedEffect(refId, byGrams) { runCatching { focus.requestFocus() } }

    Column(modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                catalog.nameOf(kind, refId) ?: "",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.Outlined.Close, "Back to search") }
        }
        if (recipe != null && canUseGrams) {
            SingleChoiceSegmentedButtonRow(Modifier.padding(vertical = 8.dp)) {
                SegmentedButton(!byGrams, { byGrams = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Portions") }
                SegmentedButton(byGrams, { byGrams = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Grams") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            OutlinedTextField(
                value = field,
                onValueChange = { v -> field = v.copy(text = v.text.filter { it.isDigit() || it == ',' || it == '.' }) },
                label = { Text(if (byGrams) "Amount" else "Portions") },
                suffix = { Text(if (byGrams) "g" else "") },
                singleLine = true,
                isError = field.text.isNotEmpty() && amount == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { amount?.let(onAdd) }),
                modifier = Modifier.width(160.dp).focusRequester(focus),
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(macros?.let { "${formatKcal(it.kcal)} kcal" } ?: "–", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(macros?.let { macroLine(it, withKcal = false) } ?: "", style = MaterialTheme.typography.bodyMedium)
                if (batch && amount?.portions != null) {
                    Text(catalog.amountLabel(kind, refId, amount), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (budget != null && macros != null && status != null) {
            ImpactPreview(budget, macros, status, hint, onHint = { h ->
                val t = formatNumber((if (byGrams) h.grams else h.portions) ?: return@ImpactPreview, 2)
                field = TextFieldValue(t, TextRange(t.length))
            })
        }
        val chips: List<Pair<String, Double>> = if (byGrams) {
            listOf(50.0, 100.0, 150.0, 200.0).map { "${it.toInt()} g" to it } + (food?.units?.map { it.label to it.grams } ?: emptyList())
        } else {
            listOf("½" to 0.5, "¾" to 0.75, "1" to 1.0, "1½" to 1.5, "2" to 2.0)
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chips.forEach { (label, v) ->
                val t = formatNumber(v, 2)
                SuggestionChip(
                    onClick = { field = TextFieldValue(t, TextRange(t.length)) },
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onDone != null) {
                OutlinedButton(
                    onClick = { amount?.let(onDone) },
                    enabled = amount != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Add & close") }
            }
            Button(onClick = { amount?.let(onAdd) }, enabled = amount != null, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(addLabel)
            }
        }
    }
}

@Composable
fun QuickAddDialog(onDismiss: () -> Unit, onAdd: (String, Macros) -> Unit, initialLabel: String = "", initial: Macros? = null, confirm: String = "Add") {
    var label by remember { mutableStateOf(initialLabel) }
    var kcal by remember { mutableStateOf(initial?.kcal?.toFieldText() ?: "") }
    var p by remember { mutableStateOf(initial?.protein?.takeIf { it > 0 }.toFieldText()) }
    var c by remember { mutableStateOf(initial?.carbs?.takeIf { it > 0 }.toFieldText()) }
    var f by remember { mutableStateOf(initial?.fat?.takeIf { it > 0 }.toFieldText()) }
    val kcalValue = parseDecimal(kcal)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick add") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    label, { label = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Meal out") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                NumberField(kcal, { kcal = it }, "kcal", Modifier.fillMaxWidth(), decimals = false)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(p, { p = it }, "Protein", Modifier.weight(1f), suffix = "g")
                    NumberField(c, { c = it }, "Carbs", Modifier.weight(1f), suffix = "g")
                    NumberField(f, { f = it }, "Fat", Modifier.weight(1f), suffix = "g")
                }
                Text("Protein, carbs and fat are optional.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                enabled = kcalValue != null,
                onClick = {
                    onAdd(
                        label.ifBlank { "Quick add" },
                        Macros(kcalValue ?: 0.0, parseDecimal(p) ?: 0.0, parseDecimal(c) ?: 0.0, parseDecimal(f) ?: 0.0),
                    )
                },
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
