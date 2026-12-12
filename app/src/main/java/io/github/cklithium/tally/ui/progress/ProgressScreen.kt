package io.github.cklithium.tally.ui.progress

import android.graphics.BitmapFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.cklithium.tally.data.db.WeighIn
import io.github.cklithium.tally.domain.formatGrams
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.domain.formatNumber
import io.github.cklithium.tally.domain.formatSigned
import io.github.cklithium.tally.ui.components.EmptyState
import io.github.cklithium.tally.ui.components.tallyViewModel
import io.github.cklithium.tally.ui.components.undo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen() {
    val vm = tallyViewModel { ProgressViewModel(it) }
    val all by vm.all.collectAsStateWithLifecycle()
    val range by vm.range.collectAsStateWithLifecycle()
    val metric by vm.metric.collectAsStateWithLifecycle()
    val selectedId by vm.selectedId.collectAsStateWithLifecycle()
    val intake by vm.intake.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf<WeighIn?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<String?>(null) }
    var compare by remember { mutableStateOf(false) }

    // Thumbnails decoded once (128 px files), drawn into the chart.
    val thumbNames = all.mapNotNull { it.thumbFile }
    val thumbs by produceState(emptyMap<String, ImageBitmap>(), thumbNames) {
        value = withContext(Dispatchers.IO) {
            thumbNames.mapNotNull { n -> BitmapFactory.decodeFile(vm.photos.file(n).path)?.let { n to it.asImageBitmap() } }.toMap()
        }
    }

    fun delete(w: WeighIn) = scope.launch {
        vm.deleteRow(w)
        var undone = false
        undo(snackbar, "Deleted weigh-in of ${LocalDate.parse(w.date).format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))}") {
            undone = true; vm.restore(w)
        }
        if (!undone) vm.purgePhotos(w)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Progress") }) },
        floatingActionButton = {
            if (all.isNotEmpty()) ExtendedFloatingActionButton(
                onClick = { sheet = null; sheetOpen = true },
                icon = { Icon(Icons.Outlined.Add, null) },
                text = { Text("Weigh-in") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (all.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.MonitorWeight,
                title = "No weigh-ins yet",
                text = "Log your weight once a week, with an optional photo and measurements.",
                action = "Add first weigh-in",
                onAction = { sheet = null; sheetOpen = true },
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }

        val today = LocalDate.now()
        val from = range.days?.let { today.minusDays(it) } ?: LocalDate.parse(all.first().date)
        val inRange = all.filter { !LocalDate.parse(it.date).isBefore(from) }
        val points = inRange.mapNotNull { w -> metric.get(w)?.let { ChartPoint(w.id, LocalDate.parse(w.date), it, w.thumbFile) } }
        val chartTo = maxOf(today, LocalDate.parse(all.last().date))
        val selected = all.firstOrNull { it.id == selectedId }
        val withPhotos = all.filter { it.photoFile != null }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Range.entries.forEach { r ->
                        FilterChip(range == r, { vm.range.value = r }, { Text(r.label) }, Modifier.heightIn(min = 48.dp))
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Metric.entries.forEach { m ->
                        FilterChip(metric == m, { vm.metric.value = m }, { Text(m.label) }, Modifier.heightIn(min = 48.dp))
                    }
                }
            }
            item {
                if (points.isEmpty()) {
                    Text(
                        "No ${metric.label.lowercase()} values in this range.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 48.dp),
                    )
                } else {
                    WeightChart(points, from, chartTo, metric.unit, selectedId, thumbs, onSelect = { vm.selectedId.value = it })
                }
            }
            if (selected != null) item {
                SelectedCard(selected, all, metric, vm, onPhoto = { viewer = selected.id }, onEdit = { sheet = selected; sheetOpen = true })
            }
            item { StatsRow(all) }
            item {
                intake?.let { i ->
                    Text(
                        "Last 7 days: ${formatKcal(i.avg.kcal)} kcal and ${formatGrams(i.avg.protein)} g protein a day on average " +
                            "(target ${formatKcal(i.targets.kcal)} / ${formatGrams(i.targets.protein)} g), from ${i.days} logged ${if (i.days == 1) "day" else "days"}.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } ?: Text("No food logged in the last 7 days.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (withPhotos.size >= 2) item {
                OutlinedButton(onClick = { compare = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Outlined.Compare, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Compare photos")
                }
            }
            item { Text("History", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(all.reversed(), key = { it.id }) { w ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = "Edit") { sheet = w; sheetOpen = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (w.thumbFile != null) {
                        AsyncImage(
                            vm.photos.file(w.thumbFile), contentDescription = "Has photo",
                            contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(CircleShape),
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(LocalDate.parse(w.date).format(dateFmt))
                        w.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                    }
                    Text("${formatNumber(w.weightKg)} kg", style = MaterialTheme.typography.titleMedium)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
            }
        }
    }

    if (sheetOpen) {
        WeighInSheet(
            vm = vm,
            editing = sheet,
            lastWeight = all.lastOrNull()?.weightKg,
            onDismiss = { sheetOpen = false },
            onDelete = { delete(it) },
        )
    }
    viewer?.let { id ->
        val entries = all.filter { it.photoFile != null }
        if (entries.isNotEmpty()) PhotoViewer(entries, id, vm.photos) { viewer = null }
    }
    if (compare) CompareDialog(all.filter { it.photoFile != null }, vm.photos) { compare = false }
}

@Composable
private fun SelectedCard(w: WeighIn, all: List<WeighIn>, metric: Metric, vm: ProgressViewModel, onPhoto: () -> Unit, onEdit: () -> Unit) {
    val values = all.mapNotNull { e -> metric.get(e)?.let { e to it } }
    val idx = values.indexOfFirst { it.first.id == w.id }
    val value = metric.get(w)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(LocalDate.parse(w.date).format(dateFmt), style = MaterialTheme.typography.labelLarge)
                Text(
                    value?.let { "${formatNumber(it)} ${metric.unit}" } ?: "No ${metric.label.lowercase()}",
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                )
                if (value != null && idx > 0) Text("${formatSigned(value - values[idx - 1].second)} ${metric.unit} since previous", style = MaterialTheme.typography.bodyMedium)
                if (value != null && idx > 0) Text("${formatSigned(value - values.first().second)} ${metric.unit} since start", style = MaterialTheme.typography.bodyMedium)
                val tape = listOfNotNull(
                    w.waistCm?.let { "Waist ${formatNumber(it)}" }, w.chestCm?.let { "Chest ${formatNumber(it)}" },
                    w.armCm?.let { "Arm ${formatNumber(it)}" }, w.thighCm?.let { "Thigh ${formatNumber(it)}" },
                )
                if (tape.isNotEmpty()) Text(tape.joinToString(" · ") + " cm", style = MaterialTheme.typography.bodySmall)
                w.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                TextButton(onClick = onEdit, contentPadding = PaddingValues(0.dp)) { Text("Edit") }
            }
            w.photoFile?.let {
                AsyncImage(
                    model = vm.photos.file(it),
                    contentDescription = "Progress photo, tap for full screen",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 96.dp, height = 128.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onPhoto),
                )
            }
        }
    }
}

@Composable
private fun StatsRow(all: List<WeighIn>) {
    val s = ProgressViewModel.stats(all) ?: return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Stat("Start", "${formatNumber(s.start)} kg")
        Stat("Current", "${formatNumber(s.current)} kg")
        Stat("Change", "${formatSigned(s.change)} kg")
        Stat("Per week (4 wk)", s.perWeek?.let { "${formatSigned(it, 2)} kg" } ?: "–")
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

