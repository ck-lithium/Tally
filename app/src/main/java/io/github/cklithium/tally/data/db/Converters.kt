package io.github.cklithium.tally.data.db

import androidx.room.TypeConverter
import io.github.cklithium.tally.domain.FoodUnit
import io.github.cklithium.tally.domain.Ingredient
import io.github.cklithium.tally.domain.TemplateItem
import kotlinx.serialization.json.Json

/** Lists are stored as JSON text. */
class Converters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter fun stringsToJson(v: List<String>): String = json.encodeToString(v)
    @TypeConverter fun jsonToStrings(v: String): List<String> = json.decodeFromString(v)

    @TypeConverter fun unitsToJson(v: List<FoodUnit>): String = json.encodeToString(v)
    @TypeConverter fun jsonToUnits(v: String): List<FoodUnit> = json.decodeFromString(v)

    @TypeConverter fun ingredientsToJson(v: List<Ingredient>): String = json.encodeToString(v)
    @TypeConverter fun jsonToIngredients(v: String): List<Ingredient> = json.decodeFromString(v)

    @TypeConverter fun templateItemsToJson(v: List<TemplateItem>): String = json.encodeToString(v)
    @TypeConverter fun jsonToTemplateItems(v: String): List<TemplateItem> = json.decodeFromString(v)
}
