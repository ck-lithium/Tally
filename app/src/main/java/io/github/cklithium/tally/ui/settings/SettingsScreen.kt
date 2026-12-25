package io.github.cklithium.tally.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cklithium.tally.BuildConfig
import io.github.cklithium.tally.data.FoodDataUpdater
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.data.settings.ThemeMode
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.formatGrams
import io.github.cklithium.tally.domain.parseDecimal
import io.github.cklithium.tally.ui.components.NumberField
import io.github.cklithium.tally.ui.components.appContainer
import io.github.cklithium.tally.ui.components.toFieldText
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)
private fun Long.asDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val c = appContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by c.settings.settings.collectAsStateWithLifecycle(null)
    val settings = s ?: return

    var backupStatus by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf<android.net.Uri?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var foodStatus by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf(false) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            backupStatus = runCatching { c.backup.export(uri) }.fold(
                { "Saved: ${it.logEntries} log entries, ${it.recipes} recipes, ${it.weighIns} weigh-ins, ${it.photos} photos." },
                { "Export failed: ${it.message}" },
            )
            busy = false
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> confirmImport = uri }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("Daily targets")
            TargetsEditor(settings) { t, auto -> scope.launch { c.settings.setTargets(t, auto) } }

            Section("Fits my day")
            BudgetSettings(
                settings,
                onTolerance = { scope.launch { c.settings.setToleranceKcal(it) } },
                onDim = { scope.launch { c.settings.setDimOver(it) } },
                onReserve = { scope.launch { c.settings.setReservePlans(it) } },
            )

            Section("Batch cooking")
            BatchDaysPicker(settings.batchDays) { day, on -> scope.launch { c.settings.setBatchDay(day, on) } }

            Section("Meal names")
            Slot.entries.forEach { slot ->
                var name by remember(slot) { mutableStateOf(settings.slotName(slot)) }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; if (it.isNotBlank()) scope.launch { c.settings.setSlotName(slot, it.trim()) } },
                    label = { Text(AppSettings.DEFAULT_SLOT_NAMES.getValue(slot)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Section("Theme")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { i, mode ->
                    SegmentedButton(
                        selected = settings.theme == mode,
                        onClick = { scope.launch { c.settings.setThemeMode(mode) } },
                        shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                    ) { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }

            Section("Backup")
            val last = settings.lastBackupAt
            val daysSince = last?.let { ChronoUnit.DAYS.between(it.asDate(), LocalDate.now()) }
            Text(
                when {
                    last == null -> "No backup yet. Export saves everything, photos included, as one .zip file you keep wherever you like."
                    daysSince!! > 30 -> "Last backup ${last.asDate().format(dateFmt)}, $daysSince days ago. A fresh one is a good idea."
                    else -> "Last backup ${last.asDate().format(dateFmt)}."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    enabled = !busy,
                    onClick = { exporter.launch("tally-backup-${LocalDate.now()}.zip") },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Export") }
                OutlinedButton(
                    enabled = !busy,
                    onClick = { importer.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Import") }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp))
            }
            backupStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }

            Section("Food data")
            Text(
                "Food list version ${settings.foodDataVersion ?: "–"}" +
                    (settings.foodDataUpdatedAt?.let { ", loaded ${it.asDate().format(dateFmt)}" } ?: "") + ".",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Update food data downloads the latest list from the app's GitHub releases. Foods you edited or added are never changed. " +
                    "This is the only time Tally uses the internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    enabled = !updating,
                    onClick = {
                        updating = true; foodStatus = null
                        scope.launch {
                            foodStatus = when (val r = c.foodData.update()) {
                                is FoodDataUpdater.Result.Updated -> "${r.added} new, ${r.updated} updated."
                                FoodDataUpdater.Result.UpToDate -> "Already up to date."
                                FoodDataUpdater.Result.Offline -> "You seem to be offline. Nothing changed; try again later."
                                is FoodDataUpdater.Result.Failed -> "Couldn't update: ${r.reason}"
                            }
                            updating = false
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Update food data") }
                if (updating) CircularProgressIndicator(Modifier.size(24.dp))
            }
            foodStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            Section("Reset")
            Text(
                "Puts the built-in foods, recipes and Sample week back to their defaults. Your own foods and recipes, logs and weigh-ins stay.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reset built-in foods and recipes") }

            Section("About")
            Text("Tally ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
            Text(
                "Everything stays on this phone: no account, no analytics, no ads.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Food values are rounded, approximate values based on USDA FoodData Central (public domain, CC0).",
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(
                onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://fdc.nal.usda.gov/".toUri())) } },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("USDA FoodData Central") }
        }
    }

    confirmImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmImport = null },
            title = { Text("Replace all data?") },
            text = { Text("Importing replaces every log, recipe, food, weigh-in and photo on this phone with the backup's contents.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = null
                    scope.launch {
                        busy = true
                        backupStatus = runCatching { c.backup.import(uri) }.fold(
                            { "Restored: ${it.logEntries} log entries, ${it.recipes} recipes, ${it.weighIns} weigh-ins, ${it.photos} photos." },
                            { "Import failed, nothing changed: ${it.message}" },
                        )
                        busy = false
                    }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { confirmImport = null }) { Text("Cancel") } },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset built-in foods and recipes?") },
            text = { Text("Changes you made to built-in foods, recipes and the Sample week are undone. Your own items and history are kept.") },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; scope.launch { c.seeds.resetSeeds(); foodStatus = "Built-in foods and recipes reset." } }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(8.dp))
    HorizontalDivider()
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

@Composable
private fun BudgetSettings(settings: AppSettings, onTolerance: (Double?) -> Unit, onDim: (Boolean) -> Unit, onReserve: (Boolean) -> Unit) {
    val default = MacroMath.tolerance(settings.effectiveTargets.kcal)
    var text by remember { mutableStateOf(settings.tolerance.toFieldText()) }
    LaunchedEffect(settings.toleranceKcal, default) {
        if (settings.toleranceKcal == null) text = default.toFieldText()
    }
    Text(
        "The add sheet and plan picker show which foods and recipes fit what is left of the day. " +
            "Up to the tolerance over counts as Tight; more than that as Over.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(
            text,
            { t ->
                text = t
                parseDecimal(t)?.let { v -> onTolerance(if (MacroMath.nearlyEqual(v, default)) null else v) }
            },
            "Over-budget tolerance",
            Modifier.weight(1f),
            suffix = "kcal",
            decimals = false,
        )
        if (settings.toleranceKcal != null) {
            TextButton(onClick = { onTolerance(null); text = default.toFieldText() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Use 5 %") }
        }
    }
    Text(
        if (settings.toleranceKcal == null) "Default: 5 % of your kcal target." else "Default would be ${default.toFieldText()} kcal (5 % of your kcal target).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SwitchRow("Dim items that don't fit", settings.dimOver, onDim)
    SwitchRow("Count planned meals as reserved", settings.reservePlans, onReserve)
}

@Composable
private fun BatchDaysPicker(selected: Set<DayOfWeek>, onToggle: (DayOfWeek, Boolean) -> Unit) {
    Text(
        "Pick the days that share cooked batches. When a batch recipe is planned or suggested for lunch or dinner on one of them, " +
            "its boxes are planned for the same meal on the next picked days, up to ${MacroMath.BATCH_DAYS - 1} days later. " +
            "On other days a batch recipe is planned for that day only.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DayOfWeek.entries.forEach { day ->
            val on = day in selected
            FilterChip(on, { onToggle(day, !on) }, { Text(day.getDisplayName(TextStyle.SHORT, Locale.UK)) }, Modifier.heightIn(min = 48.dp))
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TargetsEditor(settings: AppSettings, onSave: (Macros, Boolean) -> Unit) {
    var kcal by remember { mutableStateOf(settings.targets.kcal.toFieldText()) }
    var protein by remember { mutableStateOf(settings.targets.protein.toFieldText()) }
    var carbs by remember { mutableStateOf(settings.targets.carbs.toFieldText()) }
    var fat by remember { mutableStateOf(settings.targets.fat.toFieldText()) }
    var auto by remember { mutableStateOf(settings.carbsAuto) }

    val parsed = listOf(kcal, protein, carbs, fat).map(::parseDecimal)
    LaunchedEffect(kcal, protein, carbs, fat, auto) {
        val (k, p, cb, f) = parsed
        if (k != null && p != null && f != null && (cb != null || auto)) onSave(Macros(k, p, cb ?: settings.targets.carbs, f), auto)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(kcal, { kcal = it }, "kcal", Modifier.weight(1f), decimals = false)
        NumberField(protein, { protein = it }, "Protein", Modifier.weight(1f), suffix = "g")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (auto) {
            val k = parsed[0] ?: 0.0; val p = parsed[1] ?: 0.0; val f = parsed[3] ?: 0.0
            OutlinedTextField(
                value = formatGrams(MacroMath.autoCarbs(k, p, f)), onValueChange = {}, enabled = false,
                label = { Text("Carbs (auto)") }, suffix = { Text("g") }, modifier = Modifier.weight(1f),
            )
        } else {
            NumberField(carbs, { carbs = it }, "Carbs", Modifier.weight(1f), suffix = "g")
        }
        NumberField(fat, { fat = it }, "Fat", Modifier.weight(1f), suffix = "g")
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Carbs from the kcal left after protein and fat", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = auto, onCheckedChange = { auto = it })
    }
}
