package io.github.cklithium.tally.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.cklithium.tally.domain.FoodUnit
import io.github.cklithium.tally.domain.Ingredient
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.Source
import io.github.cklithium.tally.domain.TemplateItem
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "foods")
data class Food(
    @PrimaryKey val id: String, // seed foods: slug of the name, e.g. "chicken-breast-raw"
    val name: String,
    val aliases: List<String>,
    val category: String,
    @Embedded(prefix = "p100_") val per100g: Macros,
    val units: List<FoodUnit>,
    val source: Source,
    val userEdited: Boolean = false,
    val updatedAt: Long,
)

@Serializable
@Entity(tableName = "recipes")
data class Recipe(
    @PrimaryKey val id: String,
    val name: String,
    val tags: List<String>,
    val portions: Int,
    val ingredients: List<Ingredient>, // grams for the WHOLE recipe
    val steps: List<String>,
    val notes: String?,
    val cookedWeightG: Double?,
    val source: Source,
    val userEdited: Boolean = false,
    val updatedAt: Long,
)

@Serializable
@Entity(tableName = "log_entries", indices = [Index("date"), Index("planItemId"), Index("refId")])
data class LogEntry(
    @PrimaryKey val id: String,
    val date: String, // YYYY-MM-DD
    val slot: Slot,
    val kind: Kind,
    val refId: String?,
    val grams: Double?,
    val portions: Double?,
    val label: String,
    @Embedded val macros: Macros, // snapshot at logging time
    val planItemId: String?,
    val createdAt: Long,
)

/** Something planned for a day: a recipe (portions) or a food (grams). Pinned items stay when a day is replanned. */
@Serializable
@Entity(tableName = "plan_items", indices = [Index("date")])
data class PlanItem(
    @PrimaryKey val id: String,
    val date: String,
    val slot: Slot,
    val kind: Kind,
    val refId: String,
    val portions: Double?,
    val grams: Double?,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
)

/** A batch of a recipe cooked on [date]; its [portions] boxes count down as portions are logged. */
@Serializable
@Entity(tableName = "batch_cooks", indices = [Index("recipeId"), Index("date")])
data class BatchCook(
    @PrimaryKey val id: String,
    val recipeId: String,
    val date: String, // YYYY-MM-DD
    val portions: Int,
    @ColumnInfo(defaultValue = "0") val createdAt: Long = 0,
)

/** A dish (cooked [count] times) or a single food on the shopping list since [addedOn]. */
@Serializable
@Entity(tableName = "shopping_picks", primaryKeys = ["kind", "refId"])
data class ShoppingPick(
    val kind: Kind,
    val refId: String,
    val count: Int,
    val addedOn: String, // YYYY-MM-DD
)

/** A food ticked off the shopping list, with the grams needed at that moment (0 for a food without an amount). */
@Serializable
@Entity(tableName = "shopping_bought")
data class ShoppingBought(
    @PrimaryKey val foodId: String,
    val grams: Double,
)

@Serializable
@Entity(tableName = "week_templates")
data class WeekTemplate(
    @PrimaryKey val id: String,
    val name: String,
    val items: List<TemplateItem>,
)

@Serializable
@Entity(tableName = "weigh_ins", indices = [Index("date")])
data class WeighIn(
    @PrimaryKey val id: String,
    val date: String,
    val weightKg: Double,
    val waistCm: Double?,
    val chestCm: Double?,
    val armCm: Double?,
    val thighCm: Double?,
    val note: String?,
    val photoFile: String?,
    val thumbFile: String?,
)
