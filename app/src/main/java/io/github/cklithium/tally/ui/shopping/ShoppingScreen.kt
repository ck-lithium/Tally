package io.github.cklithium.tally.ui.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cklithium.tally.data.Catalog
import io.github.cklithium.tally.data.db.Recipe
import io.github.cklithium.tally.domain.FoodGroup
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.ShoppingDish
import io.github.cklithium.tally.domain.ShoppingList
import io.github.cklithium.tally.domain.ShoppingRow
import io.github.cklithium.tally.domain.formatInt
import io.github.cklithium.tally.domain.formatPortions
import io.github.cklithium.tally.ui.components.appContainer
import io.github.cklithium.tally.ui.components.undo
import kotlinx.coroutines.launch

private const val TO_BUY = "To buy"
private const val BATCH = "Batch dishes"
private const val OTHER = "Other recipes"

/** Pick dishes and foods below; their ingredients add up to one list to tick off at the top. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingScreen() {
    val c = appContainer()
    val scope = rememberCoroutineScope()
    val catalog by c.foods.catalog.collectAsStateWithLifecycle()
    val picks by c.shopping.picks.collectAsStateWithLifecycle(emptyList())
    val bought by c.shopping.bought.collectAsStateWithLifecycle(emptyList())
    var open by rememberSaveable { mutableStateOf(listOf(TO_BUY, BATCH, OTHER)) }
    val snackbar = remember { SnackbarHostState() }

    val counts = remember(picks) { picks.associate { (it.kind to it.refId) to it.count } }
    val rows = remember(catalog, picks, bought) {
        ShoppingList.rows(
            dishes = picks.filter { it.kind == Kind.RECIPE }.mapNotNull { p -> catalog.recipes[p.refId]?.let { ShoppingDish(it.ingredients, p.count) } },
            singles = picks.filter { it.kind == Kind.FOOD }.map { it.refId }.toSet(),
            bought = bought.associate { it.foodId to it.grams },
        ).filter { it.foodId in catalog.foods }
            .sortedWith(compareBy({ FoodGroup.of(catalog.foods.getValue(it.foodId).category) }, { catalog.foods.getValue(it.foodId).name.lowercase() }))
    }
    val (batch, other) = remember(catalog) { catalog.recipes.values.sortedBy { it.name.lowercase() }.partition(catalog::isBatch) }
    val groups = remember(catalog) {
        catalog.foods.values.sortedBy { it.name.lowercase() }.groupBy { FoodGroup.of(it.category) }.toSortedMap()
    }

    fun toggle(section: String) { open = if (section in open) open - section else open + section }
    fun setCount(kind: Kind, id: String, count: Int) = scope.launch { c.shopping.setCount(kind, id, count) }

    fun LazyListScope.dishes(title: String, recipes: List<Recipe>) {
        if (recipes.isEmpty()) return
        item(key = title) { SectionHeader(title, title in open) { toggle(title) } }
        if (title in open) items(recipes, key = { it.id }) { r ->
            DishRow(r, catalog, counts[Kind.RECIPE to r.id] ?: 0) { setCount(Kind.RECIPE, r.id, it) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Shopping") },
                actions = {
                    TextButton(
                        enabled = picks.isNotEmpty() || bought.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                val undoIt = c.shopping.clear()
                                undo(snackbar, "Shopping list cleared") { undoIt() }
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Clear") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            item(key = TO_BUY) {
                val title = if (rows.isEmpty()) TO_BUY else "$TO_BUY · ${rows.count { it.bought }} of ${rows.size} bought"
                SectionHeader(title, TO_BUY in open) { toggle(TO_BUY) }
                Text(
                    if (rows.isEmpty()) "Pick the dishes you want to cook. Their ingredients are added up here, to tick off as you buy them."
                    else "Suggest a day prefers these dishes until their portions are planned or you clear the list.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (TO_BUY in open) items(rows, key = { "buy " + it.foodId }) { row ->
                CheckRow(
                    title = catalog.foods.getValue(row.foodId).name,
                    checked = row.bought,
                    onChange = { on -> scope.launch { c.shopping.setBought(row.foodId, if (on) row.grams else null) } },
                    trailing = amountText(row),
                    dim = row.bought,
                )
            }
            dishes(BATCH, batch)
            dishes(OTHER, other)
            groups.forEach { (group, foods) ->
                item(key = group.name) { SectionHeader(group.label, group.name in open) { toggle(group.name) } }
                if (group.name in open) items(foods, key = { "food " + it.id }) { f ->
                    CheckRow(f.name, (Kind.FOOD to f.id) in counts, onChange = { setCount(Kind.FOOD, f.id, if (it) 1 else 0) })
                }
            }
        }
    }
}

private fun gramsText(grams: Double): String = "${formatInt(MacroMath.roundGrams(grams))} g"

/** "600 g", "1,200 g, 600 g bought", "450 g + extra"; nothing for a food picked without a dish. */
private fun amountText(row: ShoppingRow): String? = when {
    row.grams <= 0.0 -> null
    !row.bought && row.boughtGrams != null && row.boughtGrams > 0.0 -> "${gramsText(row.grams)}, ${gramsText(row.boughtGrams)} bought"
    row.single -> "${gramsText(row.grams)} + extra"
    else -> gramsText(row.grams)
}

@Composable
private fun SectionHeader(title: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = if (open) "Collapse" else "Expand", onClick = onToggle).padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).semantics { heading() })
        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CheckRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, trailing: String? = null, dim: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        Text(title, modifier = Modifier.weight(1f), color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A dish with what it takes to cook it; once picked, how many portions to shop for. */
@Composable
private fun DishRow(r: Recipe, catalog: Catalog, count: Int, onCount: (Int) -> Unit) {
    val ingredients = remember(r, catalog) {
        r.ingredients.mapNotNull { i -> catalog.foods[i.foodId]?.let { "${it.name} ${gramsText(i.grams)}" } }.joinToString(", ")
    }
    Column {
        Row(
            Modifier.fillMaxWidth().toggleable(count > 0, role = Role.Checkbox, onValueChange = { onCount(if (it) 1 else 0) }).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(count > 0, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.name)
                Text(
                    (r.tags + formatPortions(r.portions.toDouble())).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    ingredients,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (count > 0) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (count > 0) Row(Modifier.padding(start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onCount(count - 1) }, enabled = count > 1) { Icon(Icons.Outlined.Remove, "Shop for less ${r.name}") }
            Text(formatPortions(r.portions.toDouble() * count), style = MaterialTheme.typography.bodyMedium)
            IconButton(onClick = { onCount(count + 1) }) { Icon(Icons.Outlined.Add, "Shop for more ${r.name}") }
        }
    }
}
