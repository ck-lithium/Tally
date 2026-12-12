package io.github.cklithium.tally.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * Schema version 1. Every future change bumps the version and adds a Migration (or an
 * AutoMigration) with the exported schema in app/schemas. Never use destructive migration:
 * Obtainium updates must keep all data.
 */
@Database(
    entities = [Food::class, Recipe::class, LogEntry::class, PlanItem::class, WeekTemplate::class, WeighIn::class],
    version = 1,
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

    companion object {
        /** Add migrations here, e.g. MIGRATION_1_2. */
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>()

        fun build(context: Context): TallyDatabase =
            Room.databaseBuilder(context, TallyDatabase::class.java, "tally.db")
                .addMigrations(*MIGRATIONS)
                .build()
    }
}
