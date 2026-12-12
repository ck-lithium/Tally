package io.github.cklithium.tally.data

import io.github.cklithium.tally.data.db.Food
import io.github.cklithium.tally.data.db.Recipe
import io.github.cklithium.tally.data.db.TallyDatabase
import io.github.cklithium.tally.domain.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineScope
import java.util.UUID

class FoodRepository(private val db: TallyDatabase, scope: CoroutineScope) {
    val foods: Flow<List<Food>> = db.foods().observeAll()
    val recipes: Flow<List<Recipe>> = db.recipes().observeAll()

    /** Shared, always up to date catalog of foods and recipes. */
    val catalog: StateFlow<Catalog> = combine(foods, recipes) { f, r -> Catalog(f, r) }
        .stateIn(scope, SharingStarted.Eagerly, Catalog.EMPTY)

    fun observeFood(id: String) = db.foods().observe(id)
    fun observeRecipe(id: String) = db.recipes().observe(id)
    suspend fun food(id: String) = db.foods().get(id)
    suspend fun recipe(id: String) = db.recipes().get(id)

    /** Saving a changed seed food marks it as edited, so food data updates leave it alone. */
    suspend fun saveFood(food: Food) {
        val old = db.foods().get(food.id)
        if (old != null && old.copy(userEdited = false, updatedAt = 0) == food.copy(userEdited = false, updatedAt = 0)) return
        db.foods().upsert(food.copy(userEdited = food.source == Source.SEED, updatedAt = System.currentTimeMillis()))
    }

    /** Put a seed food back to its default values. */
    suspend fun resetFood(default: Food) = db.foods().upsert(default)

    suspend fun deleteFood(id: String) = db.foods().delete(id)

    suspend fun saveRecipe(recipe: Recipe) {
        val old = db.recipes().get(recipe.id)
        if (old != null && old.copy(userEdited = false, updatedAt = 0) == recipe.copy(userEdited = false, updatedAt = 0)) return
        db.recipes().upsert(recipe.copy(userEdited = recipe.source == Source.SEED, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteRecipe(id: String) = db.recipes().delete(id)

    /** Put back a recipe exactly as it was (Undo). */
    suspend fun restoreRecipe(recipe: Recipe) = db.recipes().upsert(recipe)

    suspend fun duplicateRecipe(id: String): String? {
        val r = db.recipes().get(id) ?: return null
        val copy = r.copy(
            id = UUID.randomUUID().toString(), name = "${r.name} (copy)", source = Source.USER,
            userEdited = false, updatedAt = System.currentTimeMillis(),
        )
        db.recipes().upsert(copy)
        return copy.id
    }

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }
}
