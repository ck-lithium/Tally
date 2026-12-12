package io.github.cklithium.tally.ui.progress

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cklithium.tally.AppContainer
import io.github.cklithium.tally.data.PhotoStore
import io.github.cklithium.tally.data.db.WeighIn
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class Range(val label: String, val days: Long?) { M1("1M", 31), M3("3M", 92), M6("6M", 183), ALL("All", null) }

enum class Metric(val label: String, val unit: String, val get: (WeighIn) -> Double?) {
    WEIGHT("Weight", "kg", { it.weightKg }),
    WAIST("Waist", "cm", { it.waistCm }),
    CHEST("Chest", "cm", { it.chestCm }),
    ARM("Arm", "cm", { it.armCm }),
    THIGH("Thigh", "cm", { it.thighCm }),
}

data class Intake(val days: Int, val avg: Macros, val targets: Macros)

data class Stats(val start: Double, val current: Double, val change: Double, val perWeek: Double?)

class ProgressViewModel(private val c: AppContainer) : ViewModel() {
    val photos: PhotoStore = c.photos
    val range = MutableStateFlow(Range.M3)
    val metric = MutableStateFlow(Metric.WEIGHT)
    val selectedId = MutableStateFlow<String?>(null)

    val all: StateFlow<List<WeighIn>> = c.weighIns.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val intake: StateFlow<Intake?> = combine(
        c.diary.logForRange(LocalDate.now().minusDays(7), LocalDate.now().minusDays(1)),
        c.settings.settings,
    ) { logs, s ->
        val days = logs.groupBy { it.date }
        if (days.isEmpty()) null
        else Intake(days.size, MacroMath.sum(logs.map { it.macros }) / days.size.toDouble(), s.effectiveTargets)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val targets = c.settings.settings.map { it.effectiveTargets }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings.DEFAULT_TARGETS)

    fun save(w: WeighIn) = viewModelScope.launch { c.weighIns.save(w); selectedId.value = w.id }

    /** Delete the row now; photos are removed only once Undo has expired. */
    suspend fun deleteRow(w: WeighIn) {
        c.db.weighIns().delete(w)
        if (selectedId.value == w.id) selectedId.value = null
    }

    suspend fun restore(w: WeighIn) = c.db.weighIns().upsert(w)
    fun purgePhotos(w: WeighIn) = c.photos.delete(w.photoFile, w.thumbFile)

    suspend fun importPhoto(uri: Uri): PhotoStore.Saved = c.photos.import(uri)
    fun newCameraUri(): Uri = c.photos.newCameraUri()

    companion object {
        fun stats(all: List<WeighIn>, today: LocalDate = LocalDate.now()): Stats? {
            if (all.isEmpty()) return null
            val first = all.first().weightKg
            val last = all.last().weightKg
            // Average change per week over the last 4 weeks: least-squares slope of the weigh-ins in that window.
            val window = all.filter { !LocalDate.parse(it.date).isBefore(today.minusDays(28)) }
            val perWeek = if (window.size < 2) null else {
                val xs = window.map { LocalDate.parse(it.date).toEpochDay().toDouble() }
                val ys = window.map { it.weightKg }
                val mx = xs.average(); val my = ys.average()
                val den = xs.sumOf { (it - mx) * (it - mx) }
                if (den == 0.0) null else xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / den * 7
            }
            return Stats(first, last, last - first, perWeek)
        }
    }
}
