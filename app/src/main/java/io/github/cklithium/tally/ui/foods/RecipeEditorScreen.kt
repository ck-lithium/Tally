package io.github.cklithium.tally.ui.foods

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.cklithium.tally.AppContainer
import io.github.cklithium.tally.data.Catalog
import io.github.cklithium.tally.data.FoodRepository
import io.github.cklithium.tally.data.db.Recipe
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.domain.Ingredient
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Source
import io.github.cklithium.tally.domain.parseDecimal
import io.github.cklithium.tally.ui.components.NumberField
import io.github.cklithium.tally.ui.components.ShareBar
import io.github.cklithium.tally.ui.components.appContainer
import io.github.cklithium.tally.ui.components.macroLine
import io.github.cklithium.tally.ui.components.tallyViewModel
import io.github.cklithium.tally.ui.components.toFieldText
import kotlinx.coroutines.launch

class IngredientRow(val key: Long, foodId: String, grams: String) {
    var foodId by mutableStateOf(foodId)
    var grams by mutableStateOf(grams)
}

/** Holds the editor's form so it survives rotation. */
class RecipeEditorViewModel(private val c: AppContainer, private val id: String?) : ViewModel() {
    var original by mutableStateOf<Recipe?>(null)
    var loaded by mutableStateOf(id == null)
    var name by mutableStateOf("")
    var portions by mutableStateOf("1")
    var tags by mutableStateOf(setOf<String>())
    val ingredients = mutableStateListOf<IngredientRow>()
    var steps by mutableStateOf("")
    var notes by mutableStateOf("")
    var cookedWeight by mutableStateOf("")
    private var nextKey = 0L

    init {
        if (id != null) viewModelScope.launch {
            c.foods.recipe(id)?.let { r ->
                original = r
                name = r.name; portions = r.portions.toString(); tags = r.tags.toSet()
                ingredients.addAll(r.ingredients.map { IngredientRow(nextKey++, it.foodId, it.grams.toFieldText()) })
                steps = r.steps.joinToString("\n"); notes = r.notes.orEmpty(); cookedWeight = r.cookedWeightG.toFieldText()
            }
            loaded = true
        }
    }

    fun add(foodId: String, grams: Double) { ingredients.add(IngredientRow(nextKey++, foodId, grams.toFieldText())) }
    fun move(i: Int, by: Int) {
        val j = i + by
        if (j in ingredients.indices) ingredients.add(j, ingredients.removeAt(i))
    }

    val portionCount: Int get() = parseDecimal(portions)?.toInt()?.coerceAtLeast(1) ?: 1

    fun parsedIngredients(): List<Ingredient> = ingredients.map { Ingredient(it.foodId, parseDecimal(it.grams) ?: 0.0) }

    fun build(): Recipe = Recipe(
        id = original?.id ?: FoodRepository.newId(),
        name = name.trim(),
        tags = RECIPE_TAGS.filter { it in tags },
        portions = portionCount,
        ingredients = parsedIngredients(),
        steps = steps.lines().map { it.trim() }.filter { it.isNotEmpty() },
        notes = notes.trim().ifEmpty { null },
        cookedWeightG = parseDecimal(cookedWeight)?.takeIf { it > 0 },
        source = original?.source ?: Source.USER,
        userEdited = original?.userEdited ?: false,
        updatedAt = System.currentTimeMillis(),
    )

    suspend fun save(): String {
        val r = build()
        c.foods.saveRecipe(r)
        return r.id
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeEditorScreen(id: String?, onDone: () -> Unit, onSavedNew: (String) -> Unit) {
    val vm = tallyViewModel(key = "recipe-edit-$id") { RecipeEditorViewModel(it, id) }
    val c = appContainer()
    val catalog by c.foods.catalog.collectAsStateWithLifecycle()
    val settings by c.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf<Int?>(null) } // -1 = add, else index to swap

    // Live macros: recomputed on every change, so removing an ingredient drops the numbers immediately.
    val total = MacroMath.recipeTotal(vm.parsedIngredients()) { catalog.foods[it]?.per100g }
    val perPortion = MacroMath.perPortion(total, vm.portionCount)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back without saving") } },
                title = { Text(if (id == null) "New recipe" else "Edit recipe") },
                actions = {
                    TextButton(
                        enabled = vm.name.isNotBlank() && vm.loaded,
                        onClick = {
                            scope.launch {
                                val newId = vm.save()
                                if (id == null) onSavedNew(newId) else onDone()
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Save") }
                },
            )
        },
        bottomBar = { MacroFooter(total, perPortion, vm.portionCount, settings.effectiveTargets) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    vm.name, { vm.name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(vm.portions, { vm.portions = it }, "Portions", Modifier.weight(1f), decimals = false)
                    NumberField(vm.cookedWeight, { vm.cookedWeight = it }, "Cooked weight (optional)", Modifier.weight(1.6f), suffix = "g")
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RECIPE_TAGS.forEach { t ->
                        FilterChip(
                            selected = t in vm.tags,
                            onClick = { vm.tags = if (t in vm.tags) vm.tags - t else vm.tags + t },
                            label = { Text(t.replaceFirstChar { it.uppercase() }) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
            item { Text("Ingredients (whole recipe)", style = MaterialTheme.typography.titleMedium) }
            itemsIndexed(vm.ingredients, key = { _, row -> row.key }) { i, row ->
                IngredientEditorRow(
                    row = row, catalog = catalog,
                    canUp = i > 0, canDown = i < vm.ingredients.lastIndex,
                    onUp = { vm.move(i, -1) }, onDown = { vm.move(i, 1) },
                    onSwap = { picker = i }, onRemove = { vm.ingredients.removeAt(i) },
                )
            }
            item {
                OutlinedButton(onClick = { picker = -1 }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add ingredient")
                }
            }
            item {
                OutlinedTextField(
                    vm.steps, { vm.steps = it }, label = { Text("Steps, one per line") }, minLines = 4, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
            item {
                OutlinedTextField(
                    vm.notes, { vm.notes = it }, label = { Text("Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        }
    }

    picker?.let { target ->
        FoodPickerDialog(
            catalog = catalog,
            title = if (target == -1) "Add ingredient" else "Swap ingredient",
            onPick = { foodId ->
                if (target == -1) vm.add(foodId, catalog.foods[foodId]?.units?.firstOrNull()?.grams ?: 100.0)
                else vm.ingredients.getOrNull(target)?.foodId = foodId
                picker = null
            },
            onDismiss = { picker = null },
        )
    }
}

@Composable
private fun IngredientEditorRow(
    row: IngredientRow, catalog: Catalog, canUp: Boolean, canDown: Boolean,
    onUp: () -> Unit, onDown: () -> Unit, onSwap: () -> Unit, onRemove: () -> Unit,
) {
    val food = catalog.foods[row.foodId]
    val m = food?.let { MacroMath.forGrams(it.per100g, parseDecimal(row.grams) ?: 0.0) } ?: Macros.ZERO
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(food?.name ?: "Missing food", maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(macroLine(m), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        NumberField(row.grams, { row.grams = it }, "Grams", Modifier.width(104.dp))
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More for ${food?.name}") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text("Move up") }, enabled = canUp, onClick = { menu = false; onUp() })
                DropdownMenuItem(text = { Text("Move down") }, enabled = canDown, onClick = { menu = false; onDown() })
                DropdownMenuItem(text = { Text("Swap food…") }, onClick = { menu = false; onSwap() })
            }
        }
        IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, "Remove ${food?.name}") }
    }
}

/** Sticky footer: total and per-portion macros against the daily targets, live. */
@Composable
private fun MacroFooter(total: Macros, perPortion: Macros, portions: Int, targets: Macros) {
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                "Per portion · ${macroLine(perPortion)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Total ($portions ${if (portions == 1) "portion" else "portions"}) · ${macroLine(total)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    ShareBar("kcal", perPortion.kcal, targets.kcal)
                    ShareBar("Carbs", perPortion.carbs, targets.carbs)
                }
                Column(Modifier.weight(1f)) {
                    ShareBar("Protein", perPortion.protein, targets.protein)
                    ShareBar("Fat", perPortion.fat, targets.fat)
                }
            }
        }
    }
}
