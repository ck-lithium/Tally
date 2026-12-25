package io.github.cklithium.tally.data

import androidx.room.withTransaction
import io.github.cklithium.tally.data.db.ShoppingBought
import io.github.cklithium.tally.data.db.ShoppingPick
import io.github.cklithium.tally.data.db.TallyDatabase
import io.github.cklithium.tally.domain.Kind
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** The shopping list: picked dishes and foods, and what has been bought. */
class ShoppingRepository(private val db: TallyDatabase) {
    private val dao = db.shopping()

    val picks: Flow<List<ShoppingPick>> = dao.observePicks()
    val bought: Flow<List<ShoppingBought>> = dao.observeBought()

    suspend fun pickedRecipes(): List<ShoppingPick> = dao.getPicks().filter { it.kind == Kind.RECIPE }

    /** Pick a dish to cook [count] times, or a food (count 1); 0 takes it off the list. */
    suspend fun setCount(kind: Kind, refId: String, count: Int) = db.withTransaction {
        if (count <= 0) return@withTransaction dao.deletePick(kind, refId)
        val old = dao.getPick(kind, refId)
        dao.upsertPick(old?.copy(count = count) ?: ShoppingPick(kind, refId, count, LocalDate.now().toString()))
        // Picking a food on its own asks for more of it, even if a dish's share is already bought.
        if (kind == Kind.FOOD && old == null) dao.deleteBought(refId)
    }

    /** Mark [grams] of a food as bought; null takes the mark away. */
    suspend fun setBought(foodId: String, grams: Double?) =
        if (grams == null) dao.deleteBought(foodId) else dao.upsertBought(ShoppingBought(foodId, grams))

    /** Empty the list; returns an Undo that puts it back. */
    suspend fun clear(): suspend () -> Unit = db.withTransaction {
        val picks = dao.getPicks()
        val bought = dao.getBought()
        dao.deleteAllPicks(); dao.deleteAllBought();
        { db.withTransaction { dao.upsertPicks(picks); dao.upsertAllBought(bought) } }
    }
}
