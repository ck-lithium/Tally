package io.github.cklithium.tally.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import io.github.cklithium.tally.domain.Kind
import kotlinx.coroutines.flow.Flow

@Dao
interface FoodDao {
    @Query("SELECT * FROM foods ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Food>>

    @Query("SELECT * FROM foods")
    suspend fun getAll(): List<Food>

    @Query("SELECT * FROM foods WHERE id = :id")
    suspend fun get(id: String): Food?

    @Query("SELECT * FROM foods WHERE id = :id")
    fun observe(id: String): Flow<Food?>

    @Upsert suspend fun upsert(food: Food)
    @Upsert suspend fun upsertAll(foods: List<Food>)

    @Query("DELETE FROM foods WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM foods")
    suspend fun deleteAll()
}

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Recipe>>

    @Query("SELECT * FROM recipes")
    suspend fun getAll(): List<Recipe>

    @Query("SELECT * FROM recipes WHERE id = :id")
    suspend fun get(id: String): Recipe?

    @Query("SELECT * FROM recipes WHERE id = :id")
    fun observe(id: String): Flow<Recipe?>

    @Upsert suspend fun upsert(recipe: Recipe)
    @Upsert suspend fun upsertAll(recipes: List<Recipe>)

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM recipes")
    suspend fun deleteAll()
}

@Dao
interface LogDao {
    @Query("SELECT * FROM log_entries WHERE date = :date ORDER BY createdAt")
    fun observeDay(date: String): Flow<List<LogEntry>>

    @Query("SELECT * FROM log_entries WHERE date BETWEEN :from AND :to")
    fun observeRange(from: String, to: String): Flow<List<LogEntry>>

    @Query("SELECT * FROM log_entries WHERE date = :date")
    suspend fun getDay(date: String): List<LogEntry>

    @Query("SELECT * FROM log_entries WHERE date BETWEEN :from AND :to")
    suspend fun getRange(from: String, to: String): List<LogEntry>

    @Query("SELECT * FROM log_entries WHERE kind != 'QUICK' ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<LogEntry>>

    @Query("SELECT DISTINCT date FROM log_entries WHERE date BETWEEN :from AND :to")
    fun observeDates(from: String, to: String): Flow<List<String>>

    @Query("SELECT * FROM log_entries WHERE planItemId = :planItemId")
    suspend fun byPlanItem(planItemId: String): List<LogEntry>

    @Query("SELECT * FROM log_entries WHERE refId = :refId ORDER BY createdAt DESC LIMIT 1")
    suspend fun latestFor(refId: String): LogEntry?

    @Query("SELECT * FROM log_entries WHERE id = :id")
    suspend fun get(id: String): LogEntry?

    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(entry: LogEntry)
    @Upsert suspend fun upsert(entry: LogEntry)
    @Upsert suspend fun upsertAll(entries: List<LogEntry>)

    @Query("DELETE FROM log_entries WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM log_entries WHERE planItemId = :planItemId")
    suspend fun deleteByPlanItem(planItemId: String)

    @Query("SELECT * FROM log_entries")
    suspend fun getAll(): List<LogEntry>

    @Query("DELETE FROM log_entries")
    suspend fun deleteAll()
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM plan_items WHERE date = :date ORDER BY createdAt")
    fun observeDay(date: String): Flow<List<PlanItem>>

    @Query("SELECT * FROM plan_items WHERE date = :date ORDER BY createdAt")
    suspend fun getDay(date: String): List<PlanItem>

    @Query("SELECT * FROM plan_items WHERE id = :id")
    suspend fun get(id: String): PlanItem?

    @Query("SELECT DISTINCT date FROM plan_items WHERE date BETWEEN :from AND :to")
    fun observeDates(from: String, to: String): Flow<List<String>>

    @Query("SELECT * FROM plan_items WHERE date BETWEEN :from AND :to ORDER BY createdAt")
    fun observeRange(from: String, to: String): Flow<List<PlanItem>>

    @Query("SELECT * FROM plan_items WHERE date BETWEEN :from AND :to ORDER BY createdAt")
    suspend fun getRange(from: String, to: String): List<PlanItem>

    @Query("UPDATE plan_items SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("DELETE FROM plan_items WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<String>)

    @Upsert suspend fun upsert(item: PlanItem)
    @Upsert suspend fun upsertAll(items: List<PlanItem>)

    @Query("DELETE FROM plan_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM plan_items WHERE date = :date")
    suspend fun deleteDay(date: String)

    @Query("SELECT * FROM plan_items")
    suspend fun getAll(): List<PlanItem>

    @Query("DELETE FROM plan_items")
    suspend fun deleteAll()
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM week_templates ORDER BY name")
    fun observeAll(): Flow<List<WeekTemplate>>

    @Query("SELECT * FROM week_templates WHERE id = :id")
    suspend fun get(id: String): WeekTemplate?

    @Upsert suspend fun upsert(t: WeekTemplate)
    @Upsert suspend fun upsertAll(t: List<WeekTemplate>)

    @Query("SELECT * FROM week_templates")
    suspend fun getAll(): List<WeekTemplate>

    @Query("DELETE FROM week_templates")
    suspend fun deleteAll()
}

@Dao
interface WeighInDao {
    @Query("SELECT * FROM weigh_ins ORDER BY date")
    fun observeAll(): Flow<List<WeighIn>>

    @Query("SELECT * FROM weigh_ins WHERE id = :id")
    suspend fun get(id: String): WeighIn?

    @Upsert suspend fun upsert(w: WeighIn)
    @Upsert suspend fun upsertAll(w: List<WeighIn>)

    @Delete suspend fun delete(w: WeighIn)

    @Query("SELECT * FROM weigh_ins")
    suspend fun getAll(): List<WeighIn>

    @Query("DELETE FROM weigh_ins")
    suspend fun deleteAll()
}

@Dao
interface BatchDao {
    @Query("SELECT * FROM batch_cooks WHERE date BETWEEN :from AND :to ORDER BY date, createdAt")
    fun observeRange(from: String, to: String): Flow<List<BatchCook>>

    @Upsert suspend fun upsert(b: BatchCook)
    @Upsert suspend fun upsertAll(b: List<BatchCook>)

    @Query("DELETE FROM batch_cooks WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM batch_cooks")
    suspend fun getAll(): List<BatchCook>

    @Query("DELETE FROM batch_cooks")
    suspend fun deleteAll()
}

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_picks")
    fun observePicks(): Flow<List<ShoppingPick>>

    @Query("SELECT * FROM shopping_bought")
    fun observeBought(): Flow<List<ShoppingBought>>

    @Query("SELECT * FROM shopping_picks WHERE kind = :kind AND refId = :refId")
    suspend fun getPick(kind: Kind, refId: String): ShoppingPick?

    @Upsert suspend fun upsertPick(p: ShoppingPick)
    @Upsert suspend fun upsertPicks(p: List<ShoppingPick>)
    @Upsert suspend fun upsertBought(b: ShoppingBought)
    @Upsert suspend fun upsertAllBought(b: List<ShoppingBought>)

    @Query("DELETE FROM shopping_picks WHERE kind = :kind AND refId = :refId")
    suspend fun deletePick(kind: Kind, refId: String)

    @Query("DELETE FROM shopping_bought WHERE foodId = :foodId")
    suspend fun deleteBought(foodId: String)

    @Query("SELECT * FROM shopping_picks")
    suspend fun getPicks(): List<ShoppingPick>

    @Query("SELECT * FROM shopping_bought")
    suspend fun getBought(): List<ShoppingBought>

    @Query("DELETE FROM shopping_picks")
    suspend fun deleteAllPicks()

    @Query("DELETE FROM shopping_bought")
    suspend fun deleteAllBought()
}
