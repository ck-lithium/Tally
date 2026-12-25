package io.github.cklithium.tally.data

import androidx.room.withTransaction
import io.github.cklithium.tally.data.db.BatchCook
import io.github.cklithium.tally.data.db.LogEntry
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.data.db.TallyDatabase
import io.github.cklithium.tally.data.db.WeekTemplate
import io.github.cklithium.tally.domain.BatchPlanner
import io.github.cklithium.tally.domain.DayMeal
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.MealOption
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.TemplateItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID

/** One day's log and plan. */
data class DayData(val date: LocalDate, val log: List<LogEntry>, val plan: List<PlanItem>)

fun PlanItem.toDayMeal(ticked: Boolean) =
    DayMeal(id, LocalDate.parse(date), slot, refId.takeIf { kind == Kind.RECIPE }, portions, fixed = pinned || ticked)

fun LogEntry.toDayMeal() = DayMeal(id, LocalDate.parse(date), slot, refId.takeIf { kind == Kind.RECIPE }, portions, fixed = true)

/** Food log, meal plan and cooked batches. */
class DiaryRepository(private val db: TallyDatabase) {
    private val log = db.log()
    private val plan = db.plan()
    private val batches = db.batches()

    fun logForDay(date: LocalDate): Flow<List<LogEntry>> = log.observeDay(date.toString())
    fun logForRange(from: LocalDate, to: LocalDate) = log.observeRange(from.toString(), to.toString())
    fun planForDay(date: LocalDate): Flow<List<PlanItem>> = plan.observeDay(date.toString())
    fun planForRange(from: LocalDate, to: LocalDate): Flow<List<PlanItem>> = plan.observeRange(from.toString(), to.toString())
    fun day(date: LocalDate): Flow<DayData> = combine(logForDay(date), planForDay(date)) { l, p -> DayData(date, l, p) }
    suspend fun logRange(from: LocalDate, to: LocalDate): List<LogEntry> = log.getRange(from.toString(), to.toString())
    suspend fun planRange(from: LocalDate, to: LocalDate): List<PlanItem> = plan.getRange(from.toString(), to.toString())
    fun batchesForRange(from: LocalDate, to: LocalDate): Flow<List<BatchCook>> = batches.observeRange(from.toString(), to.toString())
    fun loggedDates(from: LocalDate, to: LocalDate) = log.observeDates(from.toString(), to.toString())
    fun plannedDates(from: LocalDate, to: LocalDate) = plan.observeDates(from.toString(), to.toString())
    fun recentLogs(limit: Int = 400) = log.observeRecent(limit)
    val templates: Flow<List<WeekTemplate>> = db.templates().observeAll()

    suspend fun lastAmount(refId: String): LogEntry? = log.latestFor(refId)

    suspend fun addLog(
        date: LocalDate, slot: Slot, kind: Kind, refId: String?, grams: Double?, portions: Double?,
        label: String, macros: Macros,
    ): LogEntry {
        val e = LogEntry(
            id = UUID.randomUUID().toString(), date = date.toString(), slot = slot, kind = kind, refId = refId,
            grams = grams, portions = portions, label = label, macros = macros, planItemId = null,
            createdAt = System.currentTimeMillis(),
        )
        log.insert(e)
        return e
    }

    suspend fun updateLog(entry: LogEntry) = log.upsert(entry)
    suspend fun deleteLog(id: String) = log.delete(id)
    suspend fun restoreLog(entry: LogEntry) = log.upsert(entry)

    /** Log a planned item once. Ticking again while it is logged does nothing. */
    suspend fun tick(planItemId: String, catalog: Catalog) = db.withTransaction {
        if (log.byPlanItem(planItemId).isNotEmpty()) return@withTransaction
        val p = plan.get(planItemId) ?: return@withTransaction
        val macros = catalog.macrosFor(p.kind, p.refId, p.grams, p.portions) ?: return@withTransaction
        log.insert(
            LogEntry(
                id = UUID.randomUUID().toString(), date = p.date, slot = p.slot, kind = p.kind, refId = p.refId,
                grams = p.grams, portions = p.portions, label = catalog.nameOf(p.kind, p.refId) ?: "?",
                macros = macros, planItemId = p.id, createdAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun loggedFor(planItemId: String): LogEntry? = log.byPlanItem(planItemId).firstOrNull()

    /** Remove exactly the log entry made by ticking this planned item. */
    suspend fun untick(planItemId: String) = log.deleteByPlanItem(planItemId)

    suspend fun addPlan(date: LocalDate, slot: Slot, kind: Kind, refId: String, portions: Double?, grams: Double?) =
        plan.upsert(
            PlanItem(UUID.randomUUID().toString(), date.toString(), slot, kind, refId, portions, grams, System.currentTimeMillis())
        )

    /**
     * After planning a recipe by hand: on a batch-cooking day, plan its boxes for the later ones as
     * "Suggest a day" does. Returns the boxes added, for Undo.
     */
    suspend fun planBoxes(date: LocalDate, slot: Slot, recipeId: String, portions: Double?, batchDays: Set<DayOfWeek>, catalog: Catalog): List<PlanItem> =
        db.withTransaction {
            val days = BatchPlanner.laterDays(date, batchDays)
            if (portions == null || days.isEmpty()) return@withTransaction emptyList()
            val taken = planRange(days.first(), days.last()).map { it.toDayMeal(false) } + logRange(days.first(), days.last()).map { it.toDayMeal() }
            BatchPlanner.boxes(date, listOf(slot to MealOption(recipeId, portions, Macros.ZERO)), batchDays, taken, catalog::batchPortions)
                .map { newPlanItem(it.date, it.slot, Kind.RECIPE, recipeId, portions, null) }
                .also { if (it.isNotEmpty()) plan.upsertAll(it) }
        }

    suspend fun deletePlan(id: String) = plan.delete(id)
    suspend fun restorePlan(item: PlanItem) = plan.upsert(item)
    suspend fun updatePlan(item: PlanItem) = plan.upsert(item)
    suspend fun setPinned(id: String, pinned: Boolean) = plan.setPinned(id, pinned)

    /** Remove [remove] and add [add] in one go (applying a suggested day; Undo swaps the two lists). */
    suspend fun replacePlans(remove: List<PlanItem>, add: List<PlanItem>) = db.withTransaction {
        if (remove.isNotEmpty()) plan.deleteIds(remove.map { it.id })
        if (add.isNotEmpty()) plan.upsertAll(add)
    }

    fun newPlanItem(date: LocalDate, slot: Slot, kind: Kind, refId: String, portions: Double?, grams: Double?, createdAt: Long = System.currentTimeMillis()) =
        PlanItem(UUID.randomUUID().toString(), date.toString(), slot, kind, refId, portions, grams, createdAt)

    /** Record a cooked batch of [portions] boxes. */
    suspend fun addBatch(recipeId: String, date: LocalDate, portions: Int): BatchCook =
        BatchCook(UUID.randomUUID().toString(), recipeId, date.toString(), portions, System.currentTimeMillis()).also { batches.upsert(it) }

    suspend fun deleteBatch(id: String) = batches.delete(id)

    /** Clear the plan of a day. Meals already ticked stay logged. */
    suspend fun clearPlan(date: LocalDate) = plan.deleteDay(date.toString())

    /**
     * Copy a day's plan, and the foods and recipes logged without a plan, as planned items on [to].
     * Items already planned there in the same slot are skipped. Returns the number copied.
     */
    suspend fun copyDay(from: LocalDate, to: LocalDate): Int = db.withTransaction {
        val planned = plan.getDay(from.toString())
        val logged = log.getDay(from.toString()).filter { it.kind != Kind.QUICK && it.refId != null && it.planItemId == null }
        val existing = plan.getDay(to.toString()).map { Triple(it.slot, it.kind, it.refId) }.toMutableSet()
        var n = 0
        val now = System.currentTimeMillis()
        (planned.map { Plain(it.slot, it.kind, it.refId, it.portions, it.grams) } +
            logged.map { Plain(it.slot, it.kind, it.refId!!, it.portions, it.grams) }).forEach { p ->
            if (existing.add(Triple(p.slot, p.kind, p.refId))) {
                plan.upsert(PlanItem(UUID.randomUUID().toString(), to.toString(), p.slot, p.kind, p.refId, p.portions, p.grams, now + n))
                n++
            }
        }
        n
    }

    /** Fill Monday–Sunday of the week containing [anyDay] from a template. Returns items added. */
    suspend fun applyTemplate(templateId: String, anyDay: LocalDate): Int = db.withTransaction {
        val t = db.templates().get(templateId) ?: return@withTransaction 0
        val monday = anyDay.with(DayOfWeek.MONDAY)
        val existing = plan.getRange(monday.toString(), monday.plusDays(6).toString())
        val now = System.currentTimeMillis()
        var n = 0
        templateAdditions(t.items, monday, existing).forEach { (date, items) ->
            items.forEach { i ->
                plan.upsert(PlanItem(UUID.randomUUID().toString(), date.toString(), i.slot, i.kind, i.refId, i.portions, i.grams, now + n))
                n++
            }
        }
        n
    }

    /** Template items applying [templateId] would add to the week of [anyDay], and that week's log and plan. */
    suspend fun templatePreview(templateId: String, anyDay: LocalDate): TemplatePreviewData? {
        val t = db.templates().get(templateId) ?: return null
        val monday = anyDay.with(DayOfWeek.MONDAY)
        val sunday = monday.plusDays(6)
        val existing = plan.getRange(monday.toString(), sunday.toString())
        return TemplatePreviewData(t.name, monday, templateAdditions(t.items, monday, existing), existing, log.getRange(monday.toString(), sunday.toString()))
    }

    data class TemplatePreviewData(
        val name: String,
        val monday: LocalDate,
        val additions: Map<LocalDate, List<TemplateItem>>,
        val plan: List<PlanItem>,
        val log: List<LogEntry>,
    )

    private data class Plain(val slot: Slot, val kind: Kind, val refId: String, val portions: Double?, val grams: Double?)

    companion object {
        /**
         * Template items to add per date of the week starting [monday]: an item is skipped when the
         * same food or recipe is already planned in that slot on that day.
         */
        fun templateAdditions(items: List<TemplateItem>, monday: LocalDate, existing: List<PlanItem>): Map<LocalDate, List<TemplateItem>> {
            val byDate = existing.groupBy { it.date }
            return items.groupBy { it.dayOfWeek }.toSortedMap().map { (dow, dayItems) ->
                val date = monday.plusDays((dow - 1).toLong())
                val seen = byDate[date.toString()].orEmpty().map { Triple(it.slot, it.kind, it.refId) }.toMutableSet()
                date to dayItems.filter { seen.add(Triple(it.slot, it.kind, it.refId)) }
            }.toMap()
        }
    }
}
