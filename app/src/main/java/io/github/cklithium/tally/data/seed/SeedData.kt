package io.github.cklithium.tally.data.seed

import io.github.cklithium.tally.data.db.Food
import io.github.cklithium.tally.data.db.Recipe
import io.github.cklithium.tally.data.db.WeekTemplate
import io.github.cklithium.tally.domain.FoodUnit
import io.github.cklithium.tally.domain.Ingredient
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.Source
import io.github.cklithium.tally.domain.TemplateItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class FoodsFile(val version: String, val foods: List<FoodRow>)

@Serializable
data class FoodRow(
    val id: String,
    val name: String,
    val category: String = "",
    val aliases: List<String> = emptyList(),
    val per100g: StrictMacros,
    val units: List<FoodUnit> = emptyList(),
)

/** All four numbers required (no defaults), so an incomplete row fails to parse. */
@Serializable
data class StrictMacros(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double) {
    fun toMacros() = Macros(kcal, protein, carbs, fat)
}

class SeedFormatException(message: String) : Exception(message)

data class SeedRecipes(val version: String, val recipes: List<Recipe>, val templates: List<WeekTemplate>)

data class MergeResult<T>(val upserts: List<T>, val added: Int, val updated: Int)

object SeedData {
    private val json = Json { ignoreUnknownKeys = true }

    /** Parse and validate foods.json: every row needs an id, a name and four numbers >= 0. */
    fun parseFoods(text: String): FoodsFile {
        val file = try {
            json.decodeFromString<FoodsFile>(text)
        } catch (e: Exception) {
            throw SeedFormatException("Not a valid foods.json: ${e.message}")
        }
        if (file.version.isBlank()) throw SeedFormatException("Missing version")
        if (file.foods.isEmpty()) throw SeedFormatException("No foods")
        file.foods.forEach { f ->
            val m = f.per100g
            if (f.id.isBlank() || f.name.isBlank()) throw SeedFormatException("Food without id or name")
            if (listOf(m.kcal, m.protein, m.carbs, m.fat).any { it.isNaN() || it < 0 }) {
                throw SeedFormatException("Bad numbers for ${f.name}")
            }
        }
        return file
    }

    fun toFood(row: FoodRow, now: Long) = Food(
        id = row.id, name = row.name, aliases = row.aliases, category = row.category,
        per100g = row.per100g.toMacros(), units = row.units, source = Source.SEED, userEdited = false, updatedAt = now,
    )

    /**
     * Merge rules: match by id. New ids are added. Seed foods the user has not edited are updated.
     * Foods the user edited or created are never touched. Nothing is deleted.
     */
    fun mergeFoods(existing: List<Food>, incoming: List<FoodRow>, now: Long): MergeResult<Food> {
        val byId = existing.associateBy { it.id }
        var added = 0
        var updated = 0
        val upserts = incoming.mapNotNull { row ->
            val old = byId[row.id]
            when {
                old == null -> { added++; toFood(row, now) }
                old.source != Source.SEED || old.userEdited -> null
                old.name == row.name && old.aliases == row.aliases && old.category == row.category &&
                    old.per100g == row.per100g.toMacros() && old.units == row.units -> null
                else -> { updated++; toFood(row, now) }
            }
        }
        return MergeResult(upserts, added, updated)
    }

    /** Same rules as [mergeFoods] for recipes. */
    fun mergeRecipes(existing: List<Recipe>, incoming: List<Recipe>): MergeResult<Recipe> {
        val byId = existing.associateBy { it.id }
        var added = 0
        var updated = 0
        val upserts = incoming.mapNotNull { r ->
            val old = byId[r.id]
            when {
                old == null -> { added++; r }
                old.source != Source.SEED || old.userEdited -> null
                old.copy(updatedAt = r.updatedAt) == r -> null
                else -> { updated++; r }
            }
        }
        return MergeResult(upserts, added, updated)
    }

    /**
     * recipes.json: recipes with [foodId, grams] ingredients, and week templates whose day entries are
     * "recipe-id" (1 portion), "recipe-id*4" (4 portions) or "food:food-id=180" (180 g of a food).
     */
    fun parseRecipes(text: String, now: Long): SeedRecipes {
        val root = json.parseToJsonElement(text).jsonObject
        val version = root["version"]!!.jsonPrimitive.content
        val recipes = root["recipes"]!!.jsonArray.map { e ->
            val o = e.jsonObject
            Recipe(
                id = o.str("id"),
                name = o.str("name"),
                tags = o["tags"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                portions = o["portions"]!!.jsonPrimitive.content.toInt(),
                ingredients = o["ingredients"]!!.jsonArray.map {
                    val pair = it.jsonArray
                    Ingredient(pair[0].jsonPrimitive.content, pair[1].jsonPrimitive.double)
                },
                steps = o["steps"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                notes = o["notes"]?.jsonPrimitive?.content,
                cookedWeightG = null,
                source = Source.SEED,
                userEdited = false,
                updatedAt = now,
            )
        }
        val templates = root["templates"]?.jsonArray?.map { e ->
            val o = e.jsonObject
            val items = mutableListOf<TemplateItem>()
            (o["days"] as JsonObject).forEach { (day, slots) ->
                slots.jsonObject.forEach { (slot, entries) ->
                    (entries as JsonArray).forEach { entry ->
                        items += parseTemplateEntry(day.toInt(), Slot.valueOf(slot), entry.jsonPrimitive.content)
                    }
                }
            }
            WeekTemplate(o.str("id"), o.str("name"), items.sortedWith(compareBy({ it.dayOfWeek }, { it.slot.ordinal })))
        } ?: emptyList()
        return SeedRecipes(version, recipes, templates)
    }

    fun parseTemplateEntry(day: Int, slot: Slot, entry: String): TemplateItem =
        if (entry.startsWith("food:")) {
            val id = entry.removePrefix("food:").substringBefore("=")
            val grams = entry.substringAfter("=", "100").toDouble()
            TemplateItem(day, slot, Kind.FOOD, id, grams = grams)
        } else {
            val id = entry.substringBefore("*")
            val portions = entry.substringAfter("*", "1").toDouble()
            TemplateItem(day, slot, Kind.RECIPE, id, portions = portions)
        }

    private fun JsonObject.str(key: String) = this[key]!!.jsonPrimitive.content
}
