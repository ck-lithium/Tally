package io.github.cklithium.tally.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cklithium.tally.AppContainer
import io.github.cklithium.tally.data.Catalog
import io.github.cklithium.tally.data.db.LogEntry
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.data.db.WeekTemplate
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.ui.components.Amount
import io.github.cklithium.tally.ui.components.RecentItem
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

data class PlannedRow(val item: PlanItem, val name: String, val amountText: String, val macros: Macros, val checked: Boolean)
data class LoggedRow(val entry: LogEntry, val amountText: String)
data class SectionState(val slot: Slot, val name: String, val logged: Macros, val planned: List<PlannedRow>, val rows: List<LoggedRow>)

data class TodayState(
    val date: LocalDate = LocalDate.now(),
    val eaten: Macros = Macros.ZERO,
    val targets: Macros = AppSettings.DEFAULT_TARGETS,
    val sections: List<SectionState> = emptyList(),
    val hasPlan: Boolean = false,
    val settings: AppSettings = AppSettings(),
)

data class MonthMarks(val month: YearMonth, val logged: Set<LocalDate>, val planned: Set<LocalDate>)

data class RecentState(val recent: List<RecentItem> = emptyList(), val frequent: List<RecentItem> = emptyList(), val last: Map<String, Amount> = emptyMap())

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(private val c: AppContainer) : ViewModel() {
    val date = MutableStateFlow(LocalDate.now())
    val month = MutableStateFlow(YearMonth.now())
    val catalog: StateFlow<Catalog> = c.foods.catalog

    private val day = date.flatMapLatest { d ->
        combine(c.diary.logForDay(d), c.diary.planForDay(d)) { log, plan -> Triple(d, log, plan) }
    }

    val state: StateFlow<TodayState> = combine(day, catalog, c.settings.settings) { (d, log, plan), cat, s ->
        buildState(d, log, plan, cat, s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayState())

    val marks: StateFlow<MonthMarks> = month.flatMapLatest { m ->
        val from = m.atDay(1).minusDays(7)
        val to = m.atEndOfMonth().plusDays(7)
        combine(c.diary.loggedDates(from, to), c.diary.plannedDates(from, to)) { l, p ->
            MonthMarks(m, l.map(LocalDate::parse).toSet(), p.map(LocalDate::parse).toSet())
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

    fun plan(slot: Slot, kind: Kind, refId: String, amount: Amount) = viewModelScope.launch {
        c.diary.addPlan(date.value, slot, kind, refId, amount.portions, amount.grams)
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

    private fun buildState(d: LocalDate, log: List<LogEntry>, plan: List<PlanItem>, cat: Catalog, s: AppSettings): TodayState {
        val planIds = plan.map { it.id }.toSet()
        val logByPlan = log.filter { it.planItemId != null }.associateBy { it.planItemId!! }
        val sections = Slot.entries.map { slot ->
            val slotLog = log.filter { it.slot == slot }
            val planned = plan.filter { it.slot == slot }.map { p ->
                val ticked = logByPlan[p.id]
                PlannedRow(
                    item = p,
                    name = cat.nameOf(p.kind, p.refId) ?: ticked?.label ?: "Deleted item",
                    amountText = Catalog.amountText(p.grams, p.portions, cat.foods[p.refId]),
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
        return TodayState(d, MacroMath.sum(log.map { it.macros }), s.effectiveTargets, sections, plan.isNotEmpty(), s)
    }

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
        return RecentState(recent, frequent, last.mapValues { Amount(it.value.grams, it.value.portions) })
    }
}
