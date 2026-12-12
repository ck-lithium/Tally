package io.github.cklithium.tally.ui.foods

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.cklithium.tally.UndoEvent
import io.github.cklithium.tally.data.FoodRepository
import io.github.cklithium.tally.data.db.Food
import io.github.cklithium.tally.domain.FoodUnit
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Source
import io.github.cklithium.tally.domain.parseDecimal
import io.github.cklithium.tally.ui.components.NumberField
import io.github.cklithium.tally.ui.components.appContainer
import io.github.cklithium.tally.ui.components.toFieldText
import kotlinx.coroutines.launch

private class UnitRow(label: String, grams: String) {
    var label by mutableStateOf(label)
    var grams by mutableStateOf(grams)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodEditorScreen(id: String?, onDone: () -> Unit) {
    val c = appContainer()
    val scope = rememberCoroutineScope()
    var original by remember { mutableStateOf<Food?>(null) }
    var loaded by remember { mutableStateOf(id == null) }
    var name by remember { mutableStateOf("") }
    var aliases by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    val units = remember { mutableStateListOf<UnitRow>() }

    fun fill(f: Food) {
        name = f.name; aliases = f.aliases.joinToString(", "); category = f.category
        kcal = f.per100g.kcal.toFieldText(); protein = f.per100g.protein.toFieldText()
        carbs = f.per100g.carbs.toFieldText(); fat = f.per100g.fat.toFieldText()
        units.clear(); units.addAll(f.units.map { UnitRow(it.label, it.grams.toFieldText()) })
    }

    LaunchedEffect(id) {
        if (id != null) {
            c.foods.food(id)?.let { original = it; fill(it) }
            loaded = true
        }
    }

    fun build(): Food = Food(
        id = original?.id ?: FoodRepository.newId(),
        name = name.trim(),
        aliases = aliases.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        category = category.trim(),
        // Never block for missing numbers: blank counts as 0.
        per100g = Macros(parseDecimal(kcal) ?: 0.0, parseDecimal(protein) ?: 0.0, parseDecimal(carbs) ?: 0.0, parseDecimal(fat) ?: 0.0),
        units = units.mapNotNull { u -> parseDecimal(u.grams)?.takeIf { u.label.isNotBlank() && it > 0 }?.let { FoodUnit(u.label.trim(), it) } },
        source = original?.source ?: Source.USER,
        userEdited = original?.userEdited ?: false,
        updatedAt = System.currentTimeMillis(),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                title = { Text(if (id == null) "New food" else "Edit food") },
                actions = {
                    TextButton(
                        enabled = name.isNotBlank() && loaded,
                        onClick = { scope.launch { c.foods.saveFood(build()); onDone() } },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Save") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("e.g. Chicken breast (raw)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            OutlinedTextField(
                aliases, { aliases = it }, label = { Text("Also matches") }, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Comma-separated words that also find this food, e.g. chicken fillet") },
            )
            OutlinedTextField(category, { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Per 100 g", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(kcal, { kcal = it }, "kcal", Modifier.weight(1f))
                NumberField(protein, { protein = it }, "Protein", Modifier.weight(1f), suffix = "g")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(carbs, { carbs = it }, "Carbs", Modifier.weight(1f), suffix = "g")
                NumberField(fat, { fat = it }, "Fat", Modifier.weight(1f), suffix = "g")
            }
            Text("Units", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Text(
                "Optional shortcuts such as 1 egg = 50 g or 1 scoop = 30 g.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            units.forEachIndexed { i, u ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(u.label, { u.label = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.weight(1.4f))
                    NumberField(u.grams, { u.grams = it }, "=", Modifier.weight(1f), suffix = "g")
                    IconButton(onClick = { units.removeAt(i) }) { Icon(Icons.Outlined.Close, "Remove unit ${u.label}") }
                }
            }
            TextButton(onClick = { units.add(UnitRow("", "")) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add unit")
            }

            val o = original
            if (o != null) {
                Spacer(Modifier.size(8.dp))
                if (o.source == Source.SEED) {
                    OutlinedButton(
                        enabled = o.userEdited,
                        onClick = {
                            c.seeds.seedDefault(o.id)?.let { d ->
                                scope.launch { c.foods.resetFood(d); original = d; fill(d) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(if (o.userEdited) "Reset to default" else "Default values") }
                } else {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                c.foods.deleteFood(o.id)
                                c.pendingUndo.value = UndoEvent("Deleted ${o.name}") { c.foods.resetFood(o) }
                                onDone()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("Delete food", color = MaterialTheme.colorScheme.error) }
                }
                Text(
                    "Days already logged keep their numbers when you change a food.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
