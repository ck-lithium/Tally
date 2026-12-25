package io.github.cklithium.tally.ui.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cklithium.tally.data.db.LogEntry
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.defaultSlotFor
import io.github.cklithium.tally.domain.formatGrams
import io.github.cklithium.tally.domain.formatInt
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.ui.components.AddMode
import io.github.cklithium.tally.ui.components.AddSheet
import io.github.cklithium.tally.ui.components.Amount
import io.github.cklithium.tally.ui.components.AmountPanel
import io.github.cklithium.tally.ui.components.Guidance
import io.github.cklithium.tally.ui.components.MacroBar
import io.github.cklithium.tally.ui.components.PlannedDayBar
import io.github.cklithium.tally.ui.components.QuickAddDialog
import io.github.cklithium.tally.ui.components.boxesPlannedText
import io.github.cklithium.tally.ui.components.tallyViewModel
import io.github.cklithium.tally.ui.components.undo
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

private data class SheetRequest(val mode: AddMode, val slot: Slot, val swapping: PlannedRow? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(openRecipe: (String) -> Unit) {
    val vm = tallyViewModel { TodayViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val marks by vm.marks.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val boxesLeft by vm.boxesLeft.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var sheet by remember { mutableStateOf<SheetRequest?>(null) }
    var showCalendar by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var copyPicker by remember { mutableStateOf(false) }
    var templatePicker by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<LogEntry?>(null) }
    var showFixes by remember { mutableStateOf(false) }
    var suggest by remember { mutableStateOf<Boolean?>(null) } // true = replan, false = fill empty slots
    var preview by remember { mutableStateOf<TemplatePreview?>(null) }

    // Boxes planned while the plan sheet covers the snackbar: offered for Undo when it closes.
    var newBoxes by remember { mutableStateOf<List<PlanItem>>(emptyList()) }
    LaunchedEffect(sheet, newBoxes) {
        if (sheet != null || newBoxes.isEmpty()) return@LaunchedEffect
        val boxes = newBoxes
        scope.launch { undo(snackbar, boxesPlannedText(boxes)) { vm.removePlans(boxes) } }
        newBoxes = emptyList()
    }

    fun message(text: String) = scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    DateBar(
                        date = state.date,
                        onPrev = { vm.shiftDay(-1) },
                        onNext = { vm.shiftDay(1) },
                        onOpen = { vm.month.value = java.time.YearMonth.from(state.date); showCalendar = true },
                    )
                },
                actions = {
                    IconButton(onClick = { vm.month.value = java.time.YearMonth.from(state.date); showCalendar = true }) {
                        Icon(Icons.Outlined.CalendarMonth, "Open calendar")
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, "Day menu") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Copy this day to…") }, onClick = { menuOpen = false; copyPicker = true })
                            DropdownMenuItem(text = { Text("Copy yesterday") }, onClick = {
                                menuOpen = false
                                scope.launch {
                                    val n = vm.copyYesterday()
                                    message(if (n == 0) "Nothing to copy from yesterday" else "Planned $n items from yesterday")
                                }
                            })
                            DropdownMenuItem(text = { Text("Clear plan") }, enabled = state.hasPlan, onClick = {
                                menuOpen = false; vm.clearPlan(); message("Plan cleared. Logged meals stay.")
                            })
                            DropdownMenuItem(text = { Text("Replan this day") }, onClick = { menuOpen = false; suggest = true })
                            DropdownMenuItem(text = { Text("Apply week template") }, enabled = templates.isNotEmpty(), onClick = {
                                menuOpen = false
                                if (templates.size == 1) scope.launch { preview = vm.templatePreview(templates.first().id) }
                                else templatePicker = true
                            })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = { sheet = SheetRequest(AddMode.PLAN, defaultSlotFor(LocalTime.now())) },
                    modifier = Modifier.height(56.dp),
                ) {
                    Icon(Icons.Outlined.EditCalendar, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Plan")
                }
                FloatingActionButton(onClick = { sheet = SheetRequest(AddMode.LOG, defaultSlotFor(LocalTime.now())) }) {
                    Icon(Icons.Outlined.Add, "Add food")
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val density = LocalDensity.current
        val threshold = with(density) { 96.dp.toPx() }
        AnimatedContent(
            targetState = state.date,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it / 4 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * dir } + fadeOut())
            },
            label = "day",
            modifier = Modifier.fillMaxSize().padding(padding).pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (abs(total) > threshold) vm.shiftDay(if (total < 0) 1 else -1) },
                    onHorizontalDrag = { _, dx -> total += dx },
                )
            },
        ) { shownDate ->
            if (shownDate != state.date) return@AnimatedContent Box(Modifier.fillMaxSize())
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "summary") { SummaryCard(state) }
                state.planOverBy?.let { over ->
                    item(key = "over") { OverBanner(over, onFix = { showFixes = true }) }
                }
                if (state.emptySlots.isNotEmpty() && !state.date.isBefore(LocalDate.now())) {
                    item(key = "suggest") {
                        OutlinedButton(onClick = { suggest = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Suggest a day")
                        }
                    }
                }
                items(state.sections, key = { it.slot.name }) { section ->
                    MealSection(
                        section = section,
                        onTick = { row, checked -> vm.setChecked(row, checked) },
                        onOpenPlanned = { row -> if (row.item.kind == Kind.RECIPE) openRecipe(row.item.refId) },
                        onSwap = { row -> sheet = SheetRequest(AddMode.PLAN, row.item.slot, swapping = row) },
                        onPin = { row -> vm.setPinned(row, !row.pinned) },
                        onDeletePlanned = { row ->
                            scope.launch {
                                val logged = vm.removePlanned(row)
                                undo(snackbar, "Removed ${row.name} from plan") { vm.restorePlanned(row, logged) }
                            }
                        },
                        onEdit = { editing = it },
                        onDelete = { e ->
                            vm.deleteLog(e)
                            scope.launch { undo(snackbar, "Deleted ${e.label}") { vm.restoreLog(e) } }
                        },
                        onAdd = { sheet = SheetRequest(AddMode.LOG, section.slot) },
                    )
                }
            }
        }
    }

    sheet?.let { req ->
        val swapping = req.swapping
        AddSheet(
            mode = req.mode,
            initialSlot = req.slot,
            slotName = state.settings::slotName,
            catalog = catalog,
            recent = recents.recent,
            frequent = recents.frequent,
            lastAmount = { recents.last[it] },
            guidance = Guidance(
                budgetFor = { slot -> vm.budgetFor(slot, req.mode, swapping?.item?.id) },
                dim = state.settings.dimOver,
                fitsOnly = state.settings.fitsOnly,
                onFitsOnly = vm::setFitsOnly,
                boxesLeft = boxesLeft,
                plannedDay = if (req.mode == AddMode.PLAN) state.plannedDay - (swapping?.macros ?: io.github.cklithium.tally.domain.Macros.ZERO) else null,
            ),
            onAdd = { slot, kind, refId, amount ->
                when {
                    swapping != null -> scope.launch {
                        val old = vm.swap(swapping, slot, kind, refId, amount)
                        undo(snackbar, "Swapped ${swapping.name}") { vm.restorePlan(old) }
                    }
                    req.mode == AddMode.LOG -> vm.add(slot, kind, refId, amount)
                    else -> scope.launch { newBoxes = newBoxes + vm.plan(slot, kind, refId, amount) }
                }
            },
            onQuickAdd = if (req.mode == AddMode.LOG) ({ slot, label, macros -> vm.quickAdd(slot, label, macros) }) else null,
            onDismiss = { sheet = null },
            swapping = swapping?.name,
        )
    }

    if (showFixes) {
        FixSheet(
            overBy = state.planOverBy,
            fixes = remember(state) { vm.fixes() },
            onApply = { option ->
                showFixes = false
                scope.launch {
                    val old = vm.applyFix(option)
                    undo(snackbar, "Plan changed: ${option.title}") { vm.restorePlan(old) }
                }
            },
            onSuggest = { showFixes = false; suggest = true },
            onDismiss = { showFixes = false },
        )
    }

    suggest?.let { replan ->
        SuggestSheet(
            replan = replan,
            load = { vm.suggestDay(replan) },
            onApply = { day, replaced ->
                suggest = null
                scope.launch {
                    val undoIt = vm.applySuggestion(day, replaced)
                    val boxes = day.boxes.size
                    undo(snackbar, if (boxes == 0) "Planned the day" else "Planned the day and $boxes batch ${if (boxes == 1) "box" else "boxes"}") { undoIt() }
                }
            },
            onDismiss = { suggest = null },
        )
    }

    preview?.let { p ->
        TemplatePreviewDialog(
            preview = p,
            onApply = {
                preview = null
                scope.launch { message("${p.name}: planned ${vm.applyTemplate(p.templateId)} meals this week") }
            },
            onDismiss = { preview = null },
        )
    }

    if (showCalendar) {
        CalendarSheet(
            selected = state.date,
            marks = marks,
            onMonth = { vm.month.value = vm.month.value.plusMonths(it) },
            onPick = { vm.goTo(it); showCalendar = false },
            onDismiss = { showCalendar = false },
        )
    }

    editing?.let { e ->
        if (e.kind == Kind.QUICK) {
            QuickAddDialog(
                onDismiss = { editing = null },
                onAdd = { label, macros -> vm.updateQuick(e, label, macros); editing = null },
                initialLabel = e.label, initial = e.macros, confirm = "Save",
            )
        } else {
            EditAmountDialog(
                entry = e,
                catalog = catalog,
                onDismiss = { editing = null },
                onSave = { vm.updateAmount(e, it); editing = null },
                onDelete = {
                    editing = null
                    vm.deleteLog(e)
                    scope.launch { undo(snackbar, "Deleted ${e.label}") { vm.restoreLog(e) } }
                },
            )
        }
    }

    if (copyPicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = state.date.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { copyPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    copyPicker = false
                    pickerState.selectedDateMillis?.let { ms ->
                        val target = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        scope.launch {
                            val n = vm.copyDayTo(target)
                            message(if (n == 0) "Nothing new to copy" else "Planned $n items on ${target.format(dayFormat)}")
                        }
                    }
                }) { Text("Copy") }
            },
            dismissButton = { TextButton(onClick = { copyPicker = false }) { Text("Cancel") } },
        ) { DatePicker(pickerState, title = { Text("Copy this day to", Modifier.padding(start = 24.dp, top = 16.dp)) }) }
    }

    if (templatePicker) {
        AlertDialog(
            onDismissRequest = { templatePicker = false },
            title = { Text("Apply week template") },
            text = {
                Column {
                    templates.forEach { t ->
                        Text(
                            t.name,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                                templatePicker = false
                                scope.launch { preview = vm.templatePreview(t.id) }
                            }.padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { templatePicker = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DateBar(date: LocalDate, onPrev: () -> Unit, onNext: () -> Unit, onOpen: () -> Unit) {
    val today = LocalDate.now()
    val relative = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous day") }
        Column(
            Modifier.clickable(onClickLabel = "Open calendar", onClick = onOpen).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(date.format(dayFormat), style = MaterialTheme.typography.titleMedium)
            if (relative != null) Text(relative, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next day") }
    }
}

@Composable
private fun SummaryCard(state: TodayState) {
    val left = state.targets.kcal - state.eaten.kcal
    val over = left < 0
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    formatKcal(abs(left)),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (over) "kcal over" else "kcal left",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Text(
                "${formatKcal(state.eaten.kcal)} eaten of ${formatInt(MacroMath.roundKcal(state.targets.kcal))}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.hasPending) {
                Spacer(Modifier.height(8.dp))
                PlannedDayBar(state.plannedDay, state.targets, state.tolerance)
            }
            Spacer(Modifier.height(16.dp))
            MacroBar("Protein", state.eaten.protein, state.targets.protein, emphasised = true)
            Spacer(Modifier.height(10.dp))
            MacroBar("Carbs", state.eaten.carbs, state.targets.carbs)
            Spacer(Modifier.height(10.dp))
            MacroBar("Fat", state.eaten.fat, state.targets.fat)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MealSection(
    section: SectionState,
    onTick: (PlannedRow, Boolean) -> Unit,
    onOpenPlanned: (PlannedRow) -> Unit,
    onSwap: (PlannedRow) -> Unit,
    onPin: (PlannedRow) -> Unit,
    onDeletePlanned: (PlannedRow) -> Unit,
    onEdit: (LogEntry) -> Unit,
    onDelete: (LogEntry) -> Unit,
    onAdd: () -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
            Text(section.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            Text(
                "${formatKcal(section.logged.kcal)} kcal · P ${formatGrams(section.logged.protein)} g",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        section.planned.forEach { row ->
            key(row.item.id) {
                var rowMenu by remember { mutableStateOf(false) }
                val actions = buildList {
                    if (!row.checked) add(CustomAccessibilityAction("Swap ${row.name}") { onSwap(row); true })
                    add(CustomAccessibilityAction(if (row.pinned) "Unpin ${row.name}" else "Pin ${row.name}") { onPin(row); true })
                }
                Swipeable(onDelete = { onDeletePlanned(row) }, deleteLabel = "Remove ${row.name} from plan", extraActions = actions) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = row.checked,
                            onCheckedChange = { onTick(row, it) },
                            modifier = Modifier.size(48.dp).semantics {
                                this.contentDescription = (if (row.checked) "Eaten: " else "Planned: ") + row.name
                            },
                        )
                        Box(Modifier.weight(1f)) {
                            Column(
                                Modifier.fillMaxWidth().combinedClickable(
                                    onClickLabel = if (row.item.kind == Kind.RECIPE) "Open recipe" else null,
                                    onLongClickLabel = "More actions",
                                    onLongClick = { rowMenu = true },
                                    onClick = { if (row.item.kind == Kind.RECIPE) onOpenPlanned(row) else rowMenu = true },
                                ).padding(vertical = 8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (row.pinned) {
                                        Icon(Icons.Outlined.PushPin, "Pinned", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(row.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (row.checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    if (row.checked) row.amountText else "Planned · ${row.amountText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(expanded = rowMenu, onDismissRequest = { rowMenu = false }) {
                                if (!row.checked) DropdownMenuItem(text = { Text("Swap") }, onClick = { rowMenu = false; onSwap(row) })
                                DropdownMenuItem(text = { Text(if (row.pinned) "Unpin" else "Pin") }, onClick = { rowMenu = false; onPin(row) })
                                DropdownMenuItem(text = { Text("Remove from plan") }, onClick = { rowMenu = false; onDeletePlanned(row) })
                            }
                        }
                        Text("${formatKcal(row.macros.kcal)} kcal", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        section.rows.forEach { row ->
            key(row.entry.id) {
                Swipeable(onDelete = { onDelete(row.entry) }, deleteLabel = "Delete ${row.entry.label}") {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = "Change amount") { onEdit(row.entry) }
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(row.entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(row.amountText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("${formatKcal(row.entry.macros.kcal)} kcal", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        TextButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add")
        }
    }
}

/** Swipe left to delete; the parent shows Undo. Also exposed as an accessibility action. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Swipeable(onDelete: () -> Unit, deleteLabel: String, extraActions: List<CustomAccessibilityAction> = emptyList(), content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onDelete()
            state.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        modifier = Modifier.semantics { customActions = extraActions + CustomAccessibilityAction(deleteLabel) { onDelete(); true } },
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(Icons.Outlined.Delete, "Delete", tint = MaterialTheme.colorScheme.onErrorContainer) }
        },
    ) {
        Box(Modifier.background(MaterialTheme.colorScheme.surface)) { content() }
    }
}

@Composable
private fun EditAmountDialog(
    entry: LogEntry,
    catalog: io.github.cklithium.tally.data.Catalog,
    onDismiss: () -> Unit,
    onSave: (Amount) -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text = {
            Box(Modifier.heightIn(min = 260.dp)) {
                if (entry.refId != null && catalog.nameOf(entry.kind, entry.refId) != null) {
                    AmountPanel(
                        catalog = catalog,
                        kind = entry.kind,
                        refId = entry.refId,
                        initial = Amount(entry.grams, entry.portions),
                        addLabel = "Save",
                        onBack = null,
                        onAdd = onSave,
                        onDone = null,
                    )
                } else {
                    Text("${entry.label} no longer exists in your foods, so its amount can't be changed. You can still delete it.")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
