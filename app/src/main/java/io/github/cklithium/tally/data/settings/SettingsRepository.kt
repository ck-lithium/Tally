package io.github.cklithium.tally.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Slot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class AppSettings(
    val targets: Macros = DEFAULT_TARGETS,
    val carbsAuto: Boolean = false,
    val slotNames: Map<Slot, String> = DEFAULT_SLOT_NAMES,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val lastBackupAt: Long? = null,
    val foodDataVersion: String? = null,
    val foodDataUpdatedAt: Long? = null,
    val recipeDataVersion: String? = null,
) {
    /** Targets with carbs filled from kcal left after protein and fat, when that option is on. */
    val effectiveTargets: Macros
        get() = if (carbsAuto) targets.copy(carbs = MacroMath.autoCarbs(targets.kcal, targets.protein, targets.fat)) else targets

    fun slotName(slot: Slot): String = slotNames[slot]?.takeIf { it.isNotBlank() } ?: DEFAULT_SLOT_NAMES.getValue(slot)

    companion object {
        val DEFAULT_TARGETS = Macros(kcal = 2300.0, protein = 180.0, carbs = 235.0, fat = 70.0)
        val DEFAULT_SLOT_NAMES = mapOf(
            Slot.BREAKFAST to "Breakfast", Slot.LUNCH to "Lunch", Slot.DINNER to "Dinner", Slot.SNACK to "Snacks",
        )
    }
}

/** App settings in Jetpack DataStore. */
class SettingsRepository(private val store: DataStore<Preferences>) {

    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            targets = Macros(
                kcal = p[KCAL] ?: AppSettings.DEFAULT_TARGETS.kcal,
                protein = p[PROTEIN] ?: AppSettings.DEFAULT_TARGETS.protein,
                carbs = p[CARBS] ?: AppSettings.DEFAULT_TARGETS.carbs,
                fat = p[FAT] ?: AppSettings.DEFAULT_TARGETS.fat,
            ),
            carbsAuto = p[CARBS_AUTO] ?: false,
            slotNames = Slot.entries.associateWith { s -> p[slotKey(s)] ?: AppSettings.DEFAULT_SLOT_NAMES.getValue(s) },
            theme = p[THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            lastBackupAt = p[LAST_BACKUP],
            foodDataVersion = p[FOOD_VERSION],
            foodDataUpdatedAt = p[FOOD_UPDATED_AT],
            recipeDataVersion = p[RECIPE_VERSION],
        )
    }

    val themeMode: Flow<ThemeMode> = settings.map { it.theme }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setTargets(t: Macros, carbsAuto: Boolean) = store.edit {
        it[KCAL] = t.kcal; it[PROTEIN] = t.protein; it[CARBS] = t.carbs; it[FAT] = t.fat; it[CARBS_AUTO] = carbsAuto
    }

    suspend fun setSlotName(slot: Slot, name: String) = store.edit { it[slotKey(slot)] = name }
    suspend fun setThemeMode(mode: ThemeMode) = store.edit { it[THEME] = mode.name }
    suspend fun setLastBackupAt(t: Long) = store.edit { it[LAST_BACKUP] = t }
    suspend fun setFoodData(version: String, at: Long) = store.edit { it[FOOD_VERSION] = version; it[FOOD_UPDATED_AT] = at }
    suspend fun setRecipeDataVersion(version: String) = store.edit { it[RECIPE_VERSION] = version }

    /** Restores user-facing settings from a backup; keeps data-version bookkeeping of this install. */
    suspend fun restore(s: AppSettings) = store.edit {
        it[KCAL] = s.targets.kcal; it[PROTEIN] = s.targets.protein; it[CARBS] = s.targets.carbs; it[FAT] = s.targets.fat
        it[CARBS_AUTO] = s.carbsAuto
        s.slotNames.forEach { (slot, name) -> it[slotKey(slot)] = name }
        it[THEME] = s.theme.name
    }

    private companion object {
        val KCAL = doublePreferencesKey("target_kcal")
        val PROTEIN = doublePreferencesKey("target_protein")
        val CARBS = doublePreferencesKey("target_carbs")
        val FAT = doublePreferencesKey("target_fat")
        val CARBS_AUTO = booleanPreferencesKey("carbs_auto")
        val THEME = stringPreferencesKey("theme")
        val LAST_BACKUP = longPreferencesKey("last_backup_at")
        val FOOD_VERSION = stringPreferencesKey("food_data_version")
        val FOOD_UPDATED_AT = longPreferencesKey("food_data_updated_at")
        val RECIPE_VERSION = stringPreferencesKey("recipe_data_version")
        fun slotKey(s: Slot) = stringPreferencesKey("slot_name_${s.name}")
    }
}
