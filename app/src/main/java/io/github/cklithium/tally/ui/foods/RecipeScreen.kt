package io.github.cklithium.tally.ui.foods

import io.github.cklithium.tally.ui.components.sheetWindowInsets
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cklithium.tally.UndoEvent
import io.github.cklithium.tally.data.Catalog
import io.github.cklithium.tally.data.db.Recipe
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.domain.BatchInfo
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.LoggedPortion
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.defaultSlotFor
import io.github.cklithium.tally.domain.formatGrams
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.domain.formatNumber
import io.github.cklithium.tally.ui.components.AddMode
import io.github.cklithium.tally.ui.components.Amount
import io.github.cklithium.tally.ui.components.AmountPanel
import io.github.cklithium.tally.ui.components.ShareBar
import io.github.cklithium.tally.ui.components.appContainer
import io.github.cklithium.tally.ui.components.boxesPlannedText
import io.github.cklithium.tally.ui.components.boxesText
import io.github.cklithium.tally.ui.components.dayBudgetFor
import io.github.cklithium.tally.ui.components.undo
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeScreen(id: String, onBack: () -> Unit, onEdit: () -> Unit, onOpenRecipe: (String) -> Unit) {
    val c = appContainer()
    val scope = rememberCoroutineScope()
    val recipe by remember(id) { c.foods.observeRecipe(id) }.collectAsStateWithLifecycle(null)
    val catalog by c.foods.catalog.collectAsStateWithLifecycle()
    val settings by c.settings.settings.collectAsStateWithLifecycle(AppSettings())
    var menu by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf<Boolean?>(null) } // true = log, false = plan
    val snackbar = remember { SnackbarHostState() }

    // Cooked batches of this recipe: boxes left today.
    val today = remember { LocalDate.now() }
    val batches by remember(id) { c.diary.batchesForRange(today.minusDays(MacroMath.BATCH_DAYS - 1), today) }.collectAsStateWithLifecycle(emptyList())
    val recentLogs by remember { c.diary.logForRange(today.minusDays(MacroMath.BATCH_DAYS - 1), today.plusDays(MacroMath.BATCH_DAYS - 1)) }.collectAsStateWithLifecycle(emptyList())
    val boxesLeft = MacroMath.boxesLeft(
        batches.filter { it.recipeId == id }.map { BatchInfo(it.recipeId, LocalDate.parse(it.date), it.portions.toDouble(), it.createdAt) },
        recentLogs.filter { it.refId == id && it.portions != null }.map { LoggedPortion(id, LocalDate.parse(it.date), it.portions!!) },
        today,
    )[id]

    // Keep the screen on while a recipe is open (kitchen use).
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val r = recipe
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                title = { Text(r?.name ?: "", maxLines = 1) },
                actions = {
                    IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit recipe") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Duplicate") }, onClick = {
                                menu = false
                                scope.launch { c.foods.duplicateRecipe(id)?.let(onOpenRecipe) }
                            })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = {
                                menu = false
                                val gone = r ?: return@DropdownMenuItem
                                scope.launch {
                                    c.foods.deleteRecipe(gone.id)
                                    c.pendingUndo.value = UndoEvent("Deleted ${gone.name}") { c.foods.restoreRecipe(gone) }
                                    onBack()
                                }
                            })
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FilledTonalButton(onClick = { action = false }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.EditCalendar, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Plan")
                    }
                    Button(onClick = { action = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Log")
                    }
                }
            }
        },
    ) { padding ->
        if (r == null) return@Scaffold
        RecipeBody(
            r, catalog, settings.effectiveTargets, Modifier.padding(padding),
            boxesLeft = boxesLeft,
            onCooked = if (catalog.isBatch(r)) ({ portions ->
                scope.launch {
                    val b = c.diary.addBatch(r.id, today, portions)
                    undo(snackbar, "Cooked ${r.name}: $portions boxes") { c.diary.deleteBatch(b.id) }
                }
            }) else null,
        )
    }

    val mode = action
    if (mode != null && r != null) {
        RecipeActionSheet(
            recipe = r,
            catalog = catalog,
            log = mode,
            slotName = settings::slotName,
            settings = settings,
            onDismiss = { action = null },
            onConfirm = { date, slot, amount ->
                scope.launch {
                    val macros = catalog.macrosFor(Kind.RECIPE, r.id, amount.grams, amount.portions) ?: Macros.ZERO
                    if (mode) c.diary.addLog(date, slot, Kind.RECIPE, r.id, amount.grams, amount.portions, r.name, macros)
                    else c.diary.addPlan(date, slot, Kind.RECIPE, r.id, amount.portions, amount.grams)
                    action = null
                    if (mode) return@launch
                    val boxes = c.diary.planBoxes(date, slot, r.id, amount.portions, settings.batchDays, catalog)
                    if (boxes.isNotEmpty()) undo(snackbar, boxesPlannedText(boxes)) { c.diary.replacePlans(boxes, emptyList()) }
                }
            },
        )
    }
}

@Composable
private fun RecipeBody(r: Recipe, catalog: Catalog, targets: Macros, modifier: Modifier, boxesLeft: Double?, onCooked: ((Int) -> Unit)?) {
    val perPortion = catalog.perPortion(r)
    var cooking by remember(r.id, r.portions) { mutableStateOf(r.portions.toDouble()) }
    val checked = remember(r.id) { mutableStateMapOf<Int, Boolean>() }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text("Per portion", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column {
                    Text(formatKcal(perPortion.kcal), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                    Text("kcal", style = MaterialTheme.typography.bodyMedium)
                }
                BigMacro(perPortion.protein, "protein", emphasised = true)
                BigMacro(perPortion.carbs, "carbs")
                BigMacro(perPortion.fat, "fat")
            }
            Spacer(Modifier.height(12.dp))
            Text("Share of your daily target", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            ShareBar("kcal", perPortion.kcal, targets.kcal)
            ShareBar("Protein", perPortion.protein, targets.protein)
            ShareBar("Carbs", perPortion.carbs, targets.carbs)
            ShareBar("Fat", perPortion.fat, targets.fat)
            if (r.tags.isNotEmpty()) {
                Text(r.tags.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }

            Row(Modifier.padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Ingredients", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                FilledTonalIconButton(onClick = { if (cooking > 1) cooking -= 1 }, enabled = cooking > 1) { Icon(Icons.Outlined.Remove, "Fewer portions") }
                Text(
                    "${formatNumber(cooking)} ${if (cooking == 1.0) "portion" else "portions"}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                FilledTonalIconButton(onClick = { cooking += 1 }) { Icon(Icons.Outlined.Add, "More portions") }
            }
            if (cooking != r.portions.toDouble()) {
                Text(
                    "Quantities for ${formatNumber(cooking)} ${if (cooking == 1.0) "portion" else "portions"} (recipe makes ${r.portions})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                val whole = perPortion * cooking
                Text(
                    "Whole batch: ${formatKcal(whole.kcal)} kcal · ${formatGrams(whole.protein)} g protein. Logging still counts one portion at a time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onCooked != null) {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { onCooked(cooking.toInt().coerceAtLeast(1)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Cooked batch (${cooking.toInt().coerceAtLeast(1)})")
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        boxesLeft?.let(::boxesText) ?: "Records the boxes so the add sheet can show how many are left.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (boxesLeft != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        itemsIndexed(r.ingredients) { i, ing ->
            val food = catalog.foods[ing.foodId]
            val grams = MacroMath.scale(ing.grams, r.portions, cooking)
            val m = food?.let { MacroMath.forGrams(it.per100g, grams) } ?: Macros.ZERO
            val done = checked[i] == true
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { checked[i] = !done },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(done, { checked[i] = it })
                Column(Modifier.weight(1f)) {
                    Text(
                        food?.name ?: "Missing food",
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                    )
                    Text(
                        "${formatKcal(m.kcal)} kcal · P ${formatGrams(m.protein)} g",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("${formatNumber(grams, if (grams < 20) 1 else 0)} g", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        if (r.steps.isNotEmpty()) item {
            Text("Steps", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() })
        }
        itemsIndexed(r.steps) { i, step ->
            Row(Modifier.padding(vertical = 8.dp)) {
                Text("${i + 1}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(32.dp))
                Text(step, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal)
            }
        }
        item {
            if (!r.notes.isNullOrBlank()) {
                Text("Notes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() })
                Text(r.notes, style = MaterialTheme.typography.bodyLarge)
            }
            r.cookedWeightG?.let {
                Text(
                    "Cooked weight: ${formatNumber(MacroMath.scale(it, r.portions, cooking), 0)} g",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BigMacro(g: Double, label: String, emphasised: Boolean = false) {
    Column {
        Text(
            "${formatGrams(g)} g",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = if (emphasised) FontWeight.SemiBold else FontWeight.Normal,
            color = if (emphasised) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun slotForTags(tags: List<String>): Slot = when {
    "breakfast" in tags && defaultSlotFor(LocalTime.now()) == Slot.BREAKFAST -> Slot.BREAKFAST
    else -> defaultSlotFor(LocalTime.now()).let { now ->
        when {
            now.name.lowercase() in tags -> now
            "breakfast" in tags -> Slot.BREAKFAST
            "lunch" in tags -> Slot.LUNCH
            "dinner" in tags -> Slot.DINNER
            "snack" in tags || "dessert" in tags -> Slot.SNACK
            else -> now
        }
    }
}

/** Log (today) or plan (any day) a recipe: slot, date and portions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeActionSheet(
    recipe: Recipe,
    catalog: Catalog,
    log: Boolean,
    slotName: (Slot) -> String,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate, Slot, Amount) -> Unit,
) {
    val c = appContainer()
    var slot by remember { mutableStateOf(slotForTags(recipe.tags)) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    val day by remember(date) { c.diary.day(date) }.collectAsStateWithLifecycle(null)
    val budget = day?.let { dayBudgetFor(it, catalog, settings, slot, if (log) AddMode.LOG else AddMode.PLAN) }
    var picking by remember { mutableStateOf(false) }
    val fmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), contentWindowInsets = { sheetWindowInsets() }) {
        Column(Modifier.padding(horizontal = 16.dp).heightIn(min = 420.dp)) {
            Text(if (log) "Log for today" else "Plan for ${date.format(fmt)}", style = MaterialTheme.typography.titleMedium)
            if (!log) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = LocalDate.now()
                    listOf("Today" to today, "Tomorrow" to today.plusDays(1)).forEach { (label, d) ->
                        FilterChip(date == d, { date = d }, { Text(label) }, Modifier.heightIn(min = 48.dp))
                    }
                    FilterChip(false, { picking = true }, { Text("Pick a day…") }, Modifier.heightIn(min = 48.dp))
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Slot.entries.forEach { s -> FilterChip(slot == s, { slot = s }, { Text(slotName(s)) }, Modifier.heightIn(min = 48.dp)) }
            }
            AmountPanel(
                catalog = catalog,
                kind = Kind.RECIPE,
                refId = recipe.id,
                initial = Amount(portions = 1.0),
                addLabel = if (log) "Log" else "Plan",
                onBack = null,
                onAdd = { onConfirm(date, slot, it) },
                onDone = null,
                budget = budget,
                modifier = Modifier.heightIn(min = 280.dp),
            )
        }
    }
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text("OK") }
            },
        ) { DatePicker(state) }
    }
}
