package io.github.cklithium.tally.ui.components

import androidx.compose.foundation.clickable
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
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Search
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.domain.formatNumber
import io.github.cklithium.tally.domain.parseDecimal

/** An amount: grams for foods (and recipes by weight), portions for recipes. */
data class Amount(val grams: Double? = null, val portions: Double? = null)

/** A food or recipe the user logged before, with the amount used last time. */
data class RecentItem(val kind: Kind, val refId: String, val name: String, val amount: Amount, val kcal: Double)

enum class AddMode { LOG, PLAN }

/** Default amount: last used, else the food's first unit, else 100 g; recipes 1 portion. */
fun defaultAmount(catalog: Catalog, kind: Kind, refId: String, last: Amount?): Amount = last ?: when (kind) {
    Kind.RECIPE -> Amount(portions = 1.0)
    else -> Amount(grams = catalog.foods[refId]?.units?.firstOrNull()?.grams ?: 100.0)
}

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
    onAdd: (slot: Slot, kind: Kind, refId: String, amount: Amount) -> Unit,
    onQuickAdd: ((slot: Slot, label: String, macros: Macros) -> Unit)?,
    onDismiss: () -> Unit,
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

    fun add(kind: Kind, refId: String, amount: Amount) {
        onAdd(slot, kind, refId, amount)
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
                if (mode == AddMode.LOG) "Add food" else "Plan a meal",
                style = MaterialTheme.typography.titleMedium,
            )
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
                    keyboardActions = KeyboardActions(onSearch = { results.firstOrNull()?.let { selected = it.kind to it.id } }),
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                )
                lastAdded?.let {
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Added $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    if (query.text.isBlank()) {
                        if (recent.isNotEmpty()) {
                            item { ListHeader("Recent") }
                            items(recent, key = { "r" + it.refId }) { r ->
                                RecentRow(r, onAdd = { add(r.kind, r.refId, r.amount) }, onChoose = { selected = r.kind to r.refId })
                            }
                        }
                        if (frequent.isNotEmpty()) {
                            item { ListHeader("Frequent") }
                            items(frequent, key = { "f" + it.refId }) { r ->
                                RecentRow(r, onAdd = { add(r.kind, r.refId, r.amount) }, onChoose = { selected = r.kind to r.refId })
                            }
                        }
                        if (recent.isEmpty() && frequent.isEmpty()) {
                            item {
                                Text(
                                    "Type to search. Foods you log show up here for one-tap adding.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 24.dp),
                                )
                            }
                        }
                    } else {
                        if (results.isEmpty()) item {
                            Text(
                                "Nothing found for “${query.text}”. Add it in Foods, or use Quick add.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        }
                        items(results, key = { it.kind.name + it.id }) { r ->
                            ResultRow(catalog, r.kind, r.id) { selected = r.kind to r.id }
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
                    Button(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Done") }
                }
            } else {
                AmountPanel(
                    catalog = catalog,
                    kind = sel.first,
                    refId = sel.second,
                    initial = defaultAmount(catalog, sel.first, sel.second, lastAmount(sel.second)),
                    addLabel = if (mode == AddMode.LOG) "Add" else "Add to plan",
                    onBack = { selected = null },
                    onAdd = { add(sel.first, sel.second, it) },
                    onDone = { amount -> onAdd(slot, sel.first, sel.second, amount); onDismiss() },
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
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun RecentRow(r: RecentItem, onAdd: () -> Unit, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = "Add ${r.name}", onClick = onAdd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (r.kind == Kind.RECIPE) {
            Icon(Icons.AutoMirrored.Outlined.MenuBook, "Recipe", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${Catalog.amountText(r.amount.grams, r.amount.portions)} · ${formatKcal(r.kcal)} kcal",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onChoose) { Icon(Icons.Outlined.Tune, "Choose amount for ${r.name}") }
    }
}

@Composable
private fun ResultRow(catalog: Catalog, kind: Kind, id: String, onClick: () -> Unit) {
    val (name, sub) = when (kind) {
        Kind.RECIPE -> {
            val r = catalog.recipes[id]
            val pp = r?.let { catalog.perPortion(it) } ?: Macros.ZERO
            (r?.name ?: "") to "${formatKcal(pp.kcal)} kcal · P ${MacroMath.roundGrams(pp.protein)} per portion"
        }
        else -> {
            val f = catalog.foods[id]
            (f?.name ?: "") to (f?.let { "${formatKcal(it.per100g.kcal)} kcal · P ${formatNumber(it.per100g.protein)} per 100 g" } ?: "")
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        if (kind == Kind.RECIPE) {
            Icon(Icons.AutoMirrored.Outlined.MenuBook, "Recipe", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
) {
    val recipe = if (kind == Kind.RECIPE) catalog.recipes[refId] else null
    val food = if (kind == Kind.FOOD) catalog.foods[refId] else null
    val canUseGrams = kind == Kind.FOOD || recipe?.cookedWeightG != null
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
            }
        }
        val chips: List<Pair<String, Double>> = if (byGrams) {
            listOf(50.0, 100.0, 150.0, 200.0).map { "${it.toInt()} g" to it } + (food?.units?.map { it.label to it.grams } ?: emptyList())
        } else {
            listOf("½" to 0.5, "1" to 1.0, "1½" to 1.5, "2" to 2.0)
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
