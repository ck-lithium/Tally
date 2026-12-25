package io.github.cklithium.tally.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Schema version 3. Every future change bumps the version and adds a Migration (or an
 * AutoMigration) with the exported schema in app/schemas. Never use destructive migration:
 * Obtainium updates must keep all data.
 */
@Database(
    entities = [
        Food::class, Recipe::class, LogEntry::class, PlanItem::class, WeekTemplate::class, WeighIn::class, BatchCook::class,
        ShoppingPick::class, ShoppingBought::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class TallyDatabase : RoomDatabase() {
    abstract fun foods(): FoodDao
    abstract fun recipes(): RecipeDao
    abstract fun log(): LogDao
    abstract fun plan(): PlanDao
    abstract fun templates(): TemplateDao
    abstract fun weighIns(): WeighInDao
    abstract fun batches(): BatchDao
    abstract fun shopping(): ShoppingDao

    companion object {
        /** 1 → 2: planned items can be pinned; cooked batches are recorded. Adds only, keeps all rows. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `plan_items` ADD COLUMN `pinned` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `batch_cooks` (`id` TEXT NOT NULL, `recipeId` TEXT NOT NULL, `date` TEXT NOT NULL, " +
                        "`portions` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_batch_cooks_recipeId` ON `batch_cooks` (`recipeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_batch_cooks_date` ON `batch_cooks` (`date`)")
            }
        }

        /** 2 → 3: the shopping list. Adds only, keeps all rows. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `shopping_picks` (`kind` TEXT NOT NULL, `refId` TEXT NOT NULL, `count` INTEGER NOT NULL, " +
                        "`addedOn` TEXT NOT NULL, PRIMARY KEY(`kind`, `refId`))",
                )
                db.execSQL("CREATE TABLE IF NOT EXISTS `shopping_bought` (`foodId` TEXT NOT NULL, `grams` REAL NOT NULL, PRIMARY KEY(`foodId`))")
            }
        }

        /** Every migration, oldest first. */
        val MIGRATIONS = arrayOf<Migration>(MIGRATION_1_2, MIGRATION_2_3)

        fun build(context: Context): TallyDatabase =
            Room.databaseBuilder(context, TallyDatabase::class.java, "tally.db")
                .addMigrations(*MIGRATIONS)
                .build()
    }
}
