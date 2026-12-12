package io.github.cklithium.tally.data

import androidx.room.withTransaction
import io.github.cklithium.tally.data.db.LogEntry
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.data.db.TallyDatabase
import io.github.cklithium.tally.data.db.WeekTemplate
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Slot
import kotlinx.coroutines.flow.Flow
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID

/** Food log and meal plan. */
class DiaryRepository(private val db: TallyDatabase) {
    private val log = db.log()
    private val plan = db.plan()

    fun logForDay(date: LocalDate): Flow<List<LogEntry>> = log.observeDay(date.toString())
    fun logForRange(from: LocalDate, to: LocalDate) = log.observeRange(from.toString(), to.toString())
    fun planForDay(date: LocalDate): Flow<List<PlanItem>> = plan.observeDay(date.toString())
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

    suspend fun deletePlan(id: String) = plan.delete(id)
    suspend fun restorePlan(item: PlanItem) = plan.upsert(item)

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
        var n = 0
        val now = System.currentTimeMillis()
        t.items.groupBy { it.dayOfWeek }.forEach { (dow, items) ->
            val date = monday.plusDays((dow - 1).toLong())
            val existing = plan.getDay(date.toString()).map { Triple(it.slot, it.kind, it.refId) }.toMutableSet()
            items.forEach { i ->
                if (existing.add(Triple(i.slot, i.kind, i.refId))) {
                    plan.upsert(PlanItem(UUID.randomUUID().toString(), date.toString(), i.slot, i.kind, i.refId, i.portions, i.grams, now + n))
                    n++
                }
            }
        }
        n
    }

    private data class Plain(val slot: Slot, val kind: Kind, val refId: String, val portions: Double?, val grams: Double?)
}
