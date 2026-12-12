package io.github.cklithium.tally.ui.foods

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cklithium.tally.data.Catalog
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Search
import io.github.cklithium.tally.domain.formatKcal
import io.github.cklithium.tally.domain.formatNumber
import io.github.cklithium.tally.ui.components.appContainer
import io.github.cklithium.tally.ui.components.undo

val RECIPE_TAGS = listOf("breakfast", "lunch", "dinner", "snack", "dessert", "batch")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodsScreen(openFood: (String?) -> Unit, openRecipe: (String) -> Unit, newRecipe: () -> Unit) {
    val c = appContainer()
    val catalog by c.foods.catalog.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val pending by c.pendingUndo.collectAsStateWithLifecycle()

    LaunchedEffect(pending) {
        val e = pending ?: return@LaunchedEffect
        c.pendingUndo.value = null
        undo(snackbar, e.message) { e.undo() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Foods") },
                actions = {
                    TextButton(onClick = { if (tab == 0) openFood(null) else newRecipe() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("New")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(tab == 0, { tab = 0; query = "" }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Foods") }
                    SegmentedButton(tab == 1, { tab = 1; query = "" }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Recipes") }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(if (tab == 0) "Search foods" else "Search recipes") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } }) else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            }
            if (tab == 0) FoodList(catalog, query, openFood) else RecipeList(catalog, query, tag, { tag = it }, openRecipe)
        }
    }
}

@Composable
private fun FoodList(catalog: Catalog, query: String, open: (String) -> Unit) {
    val foods = remember(catalog, query) {
        if (query.isBlank()) catalog.foods.values.sortedBy { it.name.lowercase() }
        else Search.rank(catalog.searchables.filter { it.kind == Kind.FOOD }, query, limit = 200).mapNotNull { catalog.foods[it.id] }
    }
    if (foods.isEmpty()) {
        Text(
            if (query.isBlank()) "No foods yet." else "No food matches “$query”. Tap New to add it.",
            modifier = Modifier.padding(24.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        items(foods, key = { it.id }) { f ->
            Column(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { open(f.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${formatKcal(f.per100g.kcal)} kcal · P ${formatNumber(f.per100g.protein)} · C ${formatNumber(f.per100g.carbs)} · F ${formatNumber(f.per100g.fat)} per 100 g",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest)
        }
    }
}

@Composable
private fun RecipeList(catalog: Catalog, query: String, tag: String?, onTag: (String?) -> Unit, open: (String) -> Unit) {
    val recipes = remember(catalog, query, tag) {
        val base = if (query.isBlank()) catalog.recipes.values.sortedBy { it.name.lowercase() }
        else Search.rank(catalog.searchables.filter { it.kind == Kind.RECIPE }, query, limit = 200).mapNotNull { catalog.recipes[it.id] }
        base.filter { tag == null || tag in it.tags }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RECIPE_TAGS.forEach { t ->
            FilterChip(
                selected = tag == t,
                onClick = { onTag(if (tag == t) null else t) },
                label = { Text(t.replaceFirstChar { it.uppercase() }) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (recipes.isEmpty()) item {
            Text("No recipes here yet. Tap New to write one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(recipes, key = { it.id }) { r ->
            val pp = catalog.perPortion(r)
            Card(
                onClick = { open(r.id) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${formatKcal(pp.kcal)} kcal · ${MacroMath.roundGrams(pp.protein)} g protein per portion",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (r.tags.isNotEmpty()) Text(
                        r.tags.joinToString(" · ") + if (r.portions > 1) " · ${r.portions} portions" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
