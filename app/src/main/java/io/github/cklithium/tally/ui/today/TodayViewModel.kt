package io.github.cklithium.tally.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cklithium.tally.AppContainer
import io.github.cklithium.tally.data.Catalog
import io.github.cklithium.tally.data.DayData
import io.github.cklithium.tally.data.db.LogEntry
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.data.db.WeekTemplate
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.data.toDayMeal
import io.github.cklithium.tally.domain.BatchBox
import io.github.cklithium.tally.domain.BatchInfo
import io.github.cklithium.tally.domain.BatchPlanner
import io.github.cklithium.tally.domain.DayBudget
import io.github.cklithium.tally.domain.DayPlanInput
import io.github.cklithium.tally.domain.DayPlanner
import io.github.cklithium.tally.domain.DaySuggestion
import io.github.cklithium.tally.domain.FixAlternative
import io.github.cklithium.tally.domain.FixItem
import io.github.cklithium.tally.domain.FixKind
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.LoggedPortion
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.MealOption
import io.github.cklithium.tally.domain.PlanFix
import io.github.cklithium.tally.domain.ShoppedDish
import io.github.cklithium.tally.domain.ShoppingList
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.formatNumber
import io.github.cklithium.tally.domain.formatPortions
import io.github.cklithium.tally.domain.slotsForTags
import io.github.cklithium.tally.ui.components.AddMode
import io.github.cklithium.tally.ui.components.Amount
import io.github.cklithium.tally.ui.components.RecentItem
import io.github.cklithium.tally.ui.components.dayBudgetFor
import io.github.cklithium.tally.ui.components.defaultAmount
import io.github.cklithium.tally.ui.components.joinNames
import io.github.cklithium.tally.ui.components.plannedCosts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class PlannedRow(val item: PlanItem, val name: String, val amountText: String, val macros: Macros, val checked: Boolean) {
    val pinned: Boolean get() = item.pinned
}
data class LoggedRow(val entry: LogEntry, val amountText: String)
data class SectionState(val slot: Slot, val name: String, val logged: Macros, val planned: List<PlannedRow>, val rows: List<LoggedRow>)

data class TodayState(
    val date: LocalDate = LocalDate.now(),
    val eaten: Macros = Macros.ZERO,
    val targets: Macros = AppSettings.DEFAULT_TARGETS,
    val sections: List<SectionState> = emptyList(),
    val hasPlan: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val day: DayData = DayData(date, emptyList(), emptyList()),
    /** Eaten plus every planned item not ticked yet. */
    val plannedDay: Macros = Macros.ZERO,
    val hasPending: Boolean = false,
    /** Slots with nothing logged or planned. */
    val emptySlots: Set<Slot> = emptySet(),
) {
    val tolerance: Double get() = settings.tolerance

    /** kcal over target when planned + eaten exceeds target + tolerance, else null. */
    val planOverBy: Double? get() = (plannedDay.kcal - targets.kcal).takeIf { hasPending && plannedDay.kcal > targets.kcal + tolerance }
}

data class MonthMarks(val month: YearMonth, val logged: Set<LocalDate>, val planned: Set<LocalDate>, val over: Set<LocalDate> = emptySet())

data class RecentState(
    val recent: List<RecentItem> = emptyList(),
    val frequent: List<RecentItem> = emptyList(),
    val last: Map<String, Amount> = emptyMap(),
    /** 1.0 for the most recently logged item, falling towards 0 for older ones. */
    val recency: Map<String, Double> = emptyMap(),
)

/** One fix offered by "Fix it", ready to show and apply. */
data class FixOption(val fix: PlanFix, val item: PlanItem, val title: String, val detail: String)

/** A suggested day for the sheet: its meals by name and the batch boxes it also plans on later days. [miss] says how it misses the targets, if it does. */
data class SuggestedDay(val suggestion: DaySuggestion, val lines: List<Pair<String, String>>, val boxes: List<BatchBox> = emptyList(), val miss: String = "")

/** [replaced] are the planned items a suggestion takes the place of, [laterBoxes] their batch boxes on later days. */
data class Suggestions(
    val days: List<SuggestedDay>,
    val replaced: List<PlanItem>,
    val filled: Set<Slot>,
    val laterBoxes: List<PlanItem> = emptyList(),
)

data class PreviewDay(val date: LocalDate, val total: Macros, val added: Int, val over: Boolean)
data class TemplatePreview(val templateId: String, val name: String, val days: List<PreviewDay>)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(private val c: AppContainer) : ViewModel() {
    val date = MutableStateFlow(LocalDate.now())
    val month = MutableStateFlow(YearMonth.now())
    val catalog: StateFlow<Catalog> = c.foods.catalog

    private val day = date.flatMapLatest { d -> c.diary.day(d) }

    val state: StateFlow<TodayState> = combine(day, catalog, c.settings.settings) { d, cat, s ->
        buildState(d, cat, s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayState())

    /** Cooked batch boxes left per recipe on the shown day. */
    val boxesLeft: StateFlow<Map<String, Double>> = date.flatMapLatest { d ->
        val from = d.minusDays(MacroMath.BATCH_DAYS - 1)
        combine(c.diary.batchesForRange(from, d), c.diary.logForRange(from, d.plusDays(MacroMath.BATCH_DAYS - 1))) { batches, logs ->
            MacroMath.boxesLeft(
                batches.map { BatchInfo(it.recipeId, LocalDate.parse(it.date), it.portions.toDouble(), it.createdAt) },
                logs.filter { it.kind == Kind.RECIPE && it.refId != null && it.portions != null }
                    .map { LoggedPortion(it.refId!!, LocalDate.parse(it.date), it.portions!!) },
                d,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val marks: StateFlow<MonthMarks> = month.flatMapLatest { m ->
        val from = m.atDay(1).minusDays(7)
        val to = m.atEndOfMonth().plusDays(7)
        val dates = combine(c.diary.loggedDates(from, to), c.diary.plannedDates(from, to)) { l, p -> l to p }
        val days = combine(c.diary.logForRange(from, to), c.diary.planForRange(from, to)) { l, p -> l to p }
        combine(dates, days, catalog, c.settings.settings) { (l, p), (logs, plans), cat, s ->
            MonthMarks(m, l.map(LocalDate::parse).toSet(), p.map(LocalDate::parse).toSet(), overDays(logs, plans, cat, s))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthMarks(YearMonth.now(), emptySet(), emptySet()))

    val recents: StateFlow<RecentState> = combine(c.diary.recentLogs(), catalog) { logs, cat -> buildRecents(logs, cat) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecentState())

    val templates: StateFlow<List<WeekTemplate>> = c.diary.templates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun goTo(d: LocalDate) { date.value = d; month.value = YearMonth.from(d) }
    fun shiftDay(days: Long) = goTo(date.value.plusDays(days))

    fun add(slot: Slot, kind: Kind, refId: String, amount: Amount) = viewModelScope.launch {
        val cat = catalog.value
        val macros = cat.macrosFor(kind, refId, amount.grams, amount.portions) ?: return@launch
        c.diary.addLog(date.value, slot, kind, refId, amount.grams, amount.portions, cat.nameOf(kind, refId) ?: "?", macros)
    }

    fun quickAdd(slot: Slot, label: String, macros: Macros) = viewModelScope.launch {
        c.diary.addLog(date.value, slot, Kind.QUICK, null, null, null, label, macros)
    }

    /** Plan an item; returns the batch boxes this also planned on later batch-cooking days. */
    suspend fun plan(slot: Slot, kind: Kind, refId: String, amount: Amount): List<PlanItem> {
        val d = date.value
        c.diary.addPlan(d, slot, kind, refId, amount.portions, amount.grams)
        return if (kind == Kind.RECIPE) c.diary.planBoxes(d, slot, refId, amount.portions, state.value.settings.batchDays, catalog.value) else emptyList()
    }

    suspend fun removePlans(items: List<PlanItem>) = c.diary.replacePlans(items, emptyList())

    /** What is available for [slot] of the shown day. */
    fun budgetFor(slot: Slot, mode: AddMode, swappingId: String? = null): DayBudget =
        dayBudgetFor(state.value.day, catalog.value, state.value.settings, slot, mode, swappingId)

    fun setFitsOnly(on: Boolean) = viewModelScope.launch { c.settings.setFitsOnly(on) }

    /** Replace a pending planned item; returns the old one for Undo. */
    suspend fun swap(row: PlannedRow, slot: Slot, kind: Kind, refId: String, amount: Amount): PlanItem {
        c.diary.updatePlan(row.item.copy(slot = slot, kind = kind, refId = refId, portions = amount.portions, grams = amount.grams, pinned = false))
        return row.item
    }

    fun restorePlan(item: PlanItem) = viewModelScope.launch { c.diary.restorePlan(item) }

    fun setPinned(row: PlannedRow, pinned: Boolean) = viewModelScope.launch { c.diary.setPinned(row.item.id, pinned) }

    // ---------------------------------------------------------------------------------------------
    // "Fix it": one-change fixes for a planned day that is over
    // ---------------------------------------------------------------------------------------------

    fun fixes(): List<FixOption> {
        val st = state.value
        val cat = catalog.value
        val pending = st.sections.flatMap { it.planned }.filter { !it.checked }
        val items = pending.map { r ->
            FixItem(r.item.id, r.item.slot, r.item.refId, r.macros, cat.isBatchRecipe(r.item.kind, r.item.refId), r.pinned)
        }
        val alternatives = cat.recipes.values.map { r ->
            FixAlternative(r.id, slotsForTags(r.tags, st.settings::slotName), cat.perPortion(r))
        }.filter { it.slots.isNotEmpty() }
        val fixes = MacroMath.planFixes(st.targets, st.tolerance, st.plannedDay, items, alternatives)
        return fixes.mapNotNull { f ->
            val row = pending.firstOrNull { it.item.id == f.itemId } ?: return@mapNotNull null
            val slot = st.settings.slotName(row.item.slot)
            val title = when (f.kind) {
                FixKind.SWAP -> "Swap ${row.name} for ${cat.nameOf(Kind.RECIPE, f.recipeId) ?: "?"}"
                FixKind.SMALLER -> "${row.name}: ${smallerText(row.item, f.factor)}"
            }
            val detail = "$slot · day ${io.github.cklithium.tally.domain.formatKcal(f.dayAfter.kcal)} kcal · " +
                "${io.github.cklithium.tally.domain.formatGrams(f.dayAfter.protein)} g protein"
            FixOption(f, row.item, title, detail)
        }
    }

    private fun smallerText(item: PlanItem, factor: Double): String = when {
        item.portions != null -> formatPortions(item.portions * factor)
        item.grams != null -> "${formatNumber(item.grams * factor, 0)} g instead of ${formatNumber(item.grams, 0)} g"
        else -> "${formatNumber(factor * 100, 0)} %"
    }

    /** Apply one fix; returns the item as it was, for Undo. */
    suspend fun applyFix(o: FixOption): PlanItem {
        val i = o.item
        val changed = when (o.fix.kind) {
            FixKind.SWAP -> i.copy(kind = Kind.RECIPE, refId = o.fix.recipeId!!, portions = 1.0, grams = null)
            FixKind.SMALLER -> i.copy(portions = i.portions?.times(o.fix.factor), grams = i.grams?.times(o.fix.factor))
        }
        c.diary.updatePlan(changed)
        return i
    }

    // ---------------------------------------------------------------------------------------------
    // "Suggest a day"
    // ---------------------------------------------------------------------------------------------

    /**
     * Balanced days for the shown date. Eaten entries always stay; [replan] keeps only pinned planned
     * items and replaces the others, otherwise every planned item stays and only empty slots are filled.
     * On a batch-cooking day, batch lunches and dinners bring boxes for the later ones (see [BatchPlanner]).
     */
    suspend fun suggestDay(replan: Boolean): Suggestions {
        val st = state.value
        val cat = catalog.value
        val s = st.settings
        val d = st.date
        val day = st.day
        val ticked = day.log.mapNotNull { it.planItemId }.toSet()
        val kept = day.plan.filter { !replan || it.pinned || it.id in ticked }
        val replaced = day.plan - kept.toSet()
        val keptPending = kept.filter { it.id !in ticked }
        val fixed = MacroMath.sum(day.log.map { it.macros }) +
            MacroMath.sum(keptPending.map { cat.macrosFor(it.kind, it.refId, it.grams, it.portions) ?: Macros.ZERO })
        val occupied = (day.log.map { it.slot } + kept.map { it.slot }).toSet()
        val fill = Slot.entries.filter { it !in occupied }.toSet()
        if (fill.isEmpty()) return Suggestions(emptyList(), replaced, fill)

        val last = recents.value.last
        val options = fill.associateWith { slot ->
            cat.recipes.values.filter { slot in slotsForTags(it.tags, s::slotName) }.map { r ->
                val portions = defaultAmount(cat, Kind.RECIPE, r.id, last[r.id]).portions ?: 1.0
                MealOption(r.id, portions, cat.perPortion(r) * portions)
            }
        }
        val nearLog = c.diary.logRange(d.minusDays(3), d.plusDays(3)).filter { it.date != d.toString() }
        val nearTicked = nearLog.mapNotNull { it.planItemId }.toSet()
        val nearPlan = c.diary.planRange(d.minusDays(3), d.plusDays(3)).filter { it.date != d.toString() }
        val nearMeals = nearPlan.map { it.toDayMeal(it.id in nearTicked) }
        val laterBoxIds = BatchPlanner.boxesOf(d, replaced.map { it.toDayMeal(false) }, nearMeals, s.batchDays, cat::batchPortions)
        val planned = nearMeals.filter { it.id !in laterBoxIds }
        val taken = planned + nearLog.map { it.toDayMeal() }
        val batchNearby = BatchPlanner.openBatches(d, planned, cat::batchPortions)
        val dinners = taken.filter { it.slot == Slot.DINNER }.mapNotNull { it.recipeId }.toSet()
        // Batch-cooking days are meant to share a dinner, so one with boxes left may repeat.
        val recentDinners = if (d.dayOfWeek in s.batchDays) dinners - batchNearby else dinners
        val input = DayPlanInput(
            target = st.targets, tolerance = st.tolerance, fixed = fixed, fill = fill, options = options,
            batchNearby = batchNearby, recentDinners = recentDinners, recency = recents.value.recency,
            alreadyPlanned = (kept.map { it.refId } + day.log.mapNotNull { it.refId }).toSet(),
            shopped = shoppedToCook(d, cat, leaving = replaced.map { it.id }.toSet() + laterBoxIds),
        )
        val all = DayPlanner.suggest(input).ifEmpty { DayPlanner.closest(input) }
        val days = all.map { sug ->
            val boxes = BatchPlanner.boxes(d, sug.meals, s.batchDays, taken, cat::batchPortions)
            val lines = sug.meals.map { (slot, m) ->
                val amount = cat.recipes[m.recipeId]?.let { r ->
                    if (cat.isBatch(r)) io.github.cklithium.tally.domain.formatPortionsOf(m.portions, r.portions) else formatPortions(m.portions)
                } ?: ""
                val also = boxes.filter { it.meal.recipeId == m.recipeId }.map { it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK) }
                s.slotName(slot) to "${cat.nameOf(Kind.RECIPE, m.recipeId) ?: "?"} · $amount" + if (also.isEmpty()) "" else " · also ${joinNames(also)}"
            }
            SuggestedDay(sug, lines, boxes, DayPlanner.missText(sug.total, st.targets, st.tolerance))
        }
        return Suggestions(days, replaced, fill, nearPlan.filter { it.id in laterBoxIds })
    }

    /** Shopped dishes with portions left for [d], not counting the planned items [leaving] the plan. */
    private suspend fun shoppedToCook(d: LocalDate, cat: Catalog, leaving: Set<String>): Set<String> {
        val shopped = c.shopping.pickedRecipes().mapNotNull { p ->
            cat.recipes[p.refId]?.let { ShoppedDish(p.refId, it.portions.toDouble() * p.count, LocalDate.parse(p.addedOn)) }
        }
        val from = shopped.minOfOrNull { it.since } ?: return emptySet()
        val to = d.plusDays(SHOPPED_DAYS)
        val plan = c.diary.planRange(from, to)
        val planIds = plan.map { it.id }.toSet()
        val used = plan.filter { it.id !in leaving }.map { it.toDayMeal(false) } +
            c.diary.logRange(from, to).filter { it.planItemId !in planIds }.map { it.toDayMeal() }
        return ShoppingList.toCook(shopped, used)
    }

    /** Plan a suggested day and its batch boxes; returns an Undo that puts every day back as it was. */
    suspend fun applySuggestion(day: SuggestedDay, replaced: List<PlanItem>): suspend () -> Unit {
        val d = date.value
        val now = System.currentTimeMillis()
        val meals = day.suggestion.meals.map { (slot, m) -> BatchBox(d, slot, m) } + day.boxes
        val added = meals.mapIndexed { i, (date, slot, m) ->
            c.diary.newPlanItem(date, slot, Kind.RECIPE, m.recipeId, m.portions, null, now + i)
        }
        c.diary.replacePlans(replaced, added)
        return { c.diary.replacePlans(added, replaced) }
    }

    // ---------------------------------------------------------------------------------------------
    // Week template preview
    // ---------------------------------------------------------------------------------------------

    suspend fun templatePreview(templateId: String): TemplatePreview? {
        val data = c.diary.templatePreview(templateId, date.value) ?: return null
        val cat = catalog.value
        val s = state.value.settings
        val target = s.effectiveTargets
        val days = (0L..6L).map { i ->
            val d = data.monday.plusDays(i)
            val log = data.log.filter { it.date == d.toString() }
            val plan = data.plan.filter { it.date == d.toString() }
            val adds = data.additions[d].orEmpty()
            val total = MacroMath.sum(log.map { it.macros }) +
                MacroMath.sum(plannedCosts(DayData(d, log, plan), cat).filter { !it.ticked }.map { it.macros }) +
                MacroMath.sum(adds.map { cat.macrosFor(it.kind, it.refId, it.grams, it.portions) ?: Macros.ZERO })
            PreviewDay(d, total, adds.size, (plan.isNotEmpty() || adds.isNotEmpty()) && total.kcal > target.kcal + s.tolerance)
        }
        return TemplatePreview(templateId, data.name, days)
    }

    fun setChecked(row: PlannedRow, checked: Boolean) = viewModelScope.launch {
        if (checked) c.diary.tick(row.item.id, catalog.value) else c.diary.untick(row.item.id)
    }

    fun deleteLog(e: LogEntry) = viewModelScope.launch { c.diary.deleteLog(e.id) }
    fun restoreLog(e: LogEntry) = viewModelScope.launch { c.diary.restoreLog(e) }

    /** Remove a planned item together with the log entry it made, if ticked. Returns that entry for Undo. */
    suspend fun removePlanned(row: PlannedRow): LogEntry? {
        val logged = c.diary.loggedFor(row.item.id)
        c.diary.deletePlan(row.item.id)
        c.diary.untick(row.item.id)
        return logged
    }

    fun restorePlanned(row: PlannedRow, logged: LogEntry?) = viewModelScope.launch {
        c.diary.restorePlan(row.item)
        logged?.let { c.diary.restoreLog(it) }
    }

    /**
     * New amount for a logged item. Uses the same current values the edit dialog previews; if the food or
     * recipe is gone, the old snapshot is scaled. Other entries keep their snapshots.
     */
    fun updateAmount(e: LogEntry, amount: Amount) = viewModelScope.launch {
        val live = catalog.value.macrosFor(e.kind, e.refId, amount.grams, amount.portions)
        val old = e.grams ?: e.portions
        val new = amount.grams ?: amount.portions ?: return@launch
        val macros = live ?: if (old != null && old > 0) e.macros * (new / old) else return@launch
        c.diary.updateLog(e.copy(grams = amount.grams, portions = amount.portions, macros = macros))
    }

    fun updateQuick(e: LogEntry, label: String, macros: Macros) = viewModelScope.launch {
        c.diary.updateLog(e.copy(label = label, macros = macros))
    }

    suspend fun copyDayTo(target: LocalDate): Int = c.diary.copyDay(date.value, target)
    suspend fun copyYesterday(): Int = c.diary.copyDay(date.value.minusDays(1), date.value)
    fun clearPlan() = viewModelScope.launch { c.diary.clearPlan(date.value) }
    suspend fun applyTemplate(id: String): Int = c.diary.applyTemplate(id, date.value)

    private fun buildState(day: DayData, cat: Catalog, s: AppSettings): TodayState {
        val (d, log, plan) = day
        val planIds = plan.map { it.id }.toSet()
        val logByPlan = log.filter { it.planItemId != null }.associateBy { it.planItemId!! }
        val sections = Slot.entries.map { slot ->
            val slotLog = log.filter { it.slot == slot }
            val planned = plan.filter { it.slot == slot }.map { p ->
                val ticked = logByPlan[p.id]
                PlannedRow(
                    item = p,
                    name = cat.nameOf(p.kind, p.refId) ?: ticked?.label ?: "Deleted item",
                    amountText = if (p.portions != null && cat.isBatchRecipe(p.kind, p.refId)) {
                        io.github.cklithium.tally.domain.formatPortionsOf(p.portions, cat.recipes.getValue(p.refId).portions)
                    } else Catalog.amountText(p.grams, p.portions, cat.foods[p.refId]),
                    macros = ticked?.macros ?: cat.macrosFor(p.kind, p.refId, p.grams, p.portions) ?: Macros.ZERO,
                    checked = ticked != null,
                )
            }
            SectionState(
                slot = slot,
                name = s.slotName(slot),
                logged = MacroMath.sum(slotLog.map { it.macros }),
                planned = planned,
                rows = slotLog.filter { it.planItemId == null || it.planItemId !in planIds }
                    .map { LoggedRow(it, if (it.kind == Kind.QUICK) "Quick add" else Catalog.amountText(it.grams, it.portions, cat.foods[it.refId])) },
            )
        }
        val eaten = MacroMath.sum(log.map { it.macros })
        val pending = sections.flatMap { it.planned }.filter { !it.checked }
        return TodayState(
            date = d, eaten = eaten, targets = s.effectiveTargets, sections = sections, hasPlan = plan.isNotEmpty(), settings = s,
            day = day,
            plannedDay = eaten + MacroMath.sum(pending.map { it.macros }),
            hasPending = pending.isNotEmpty(),
            emptySlots = sections.filter { it.planned.isEmpty() && it.rows.isEmpty() && log.none { e -> e.slot == it.slot } }.map { it.slot }.toSet(),
        )
    }

    /** Days whose plan (eaten + pending) is over target + tolerance. */
    private fun overDays(logs: List<LogEntry>, plans: List<PlanItem>, cat: Catalog, s: AppSettings): Set<LocalDate> {
        val limit = s.effectiveTargets.kcal + s.tolerance
        val logsByDate = logs.groupBy { it.date }
        return plans.groupBy { it.date }.filter { (date, dayPlans) ->
            val total = plannedDayTotalOf(DayData(LocalDate.parse(date), logsByDate[date].orEmpty(), dayPlans), cat)
            dayPlans.isNotEmpty() && total > limit
        }.keys.map(LocalDate::parse).toSet()
    }

    private fun plannedDayTotalOf(day: DayData, cat: Catalog): Double =
        io.github.cklithium.tally.ui.components.plannedDayTotal(day, cat).kcal

    private fun buildRecents(logs: List<LogEntry>, cat: Catalog): RecentState {
        val valid = logs.filter { it.refId != null && cat.nameOf(it.kind, it.refId) != null }
        val last = LinkedHashMap<String, LogEntry>()
        valid.forEach { if (it.refId!! !in last) last[it.refId] = it }
        fun item(e: LogEntry): RecentItem {
            val amount = Amount(e.grams, e.portions)
            val kcal = cat.macrosFor(e.kind, e.refId, e.grams, e.portions)?.kcal ?: e.macros.kcal
            return RecentItem(e.kind, e.refId!!, cat.nameOf(e.kind, e.refId)!!, amount, kcal)
        }
        val recent = last.values.take(6).map(::item)
        val recentIds = recent.map { it.refId }.toSet()
        val frequent = valid.groupingBy { it.refId!! }.eachCount()
            .filter { it.value >= 2 && it.key !in recentIds }
            .entries.sortedByDescending { it.value }.take(6)
            .map { item(last.getValue(it.key)) }
        val ids = last.keys.toList()
        val recency = ids.take(RECENCY_WINDOW).mapIndexed { i, id -> id to (RECENCY_WINDOW - i).toDouble() / RECENCY_WINDOW }.toMap()
        return RecentState(recent, frequent, last.mapValues { Amount(it.value.grams, it.value.portions) }, recency)
    }

    private companion object {
        /** How many of the most recently logged items count as "recently used" for suggestions. */
        const val RECENCY_WINDOW = 20

        /** How far past the shown day planned portions count as already using what was shopped. */
        const val SHOPPED_DAYS = 14L
    }
}
