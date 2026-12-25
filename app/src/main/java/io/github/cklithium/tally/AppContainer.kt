package io.github.cklithium.tally

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import io.github.cklithium.tally.data.BackupManager
import io.github.cklithium.tally.data.DiaryRepository
import io.github.cklithium.tally.data.FoodDataUpdater
import io.github.cklithium.tally.data.FoodRepository
import io.github.cklithium.tally.data.PhotoStore
import io.github.cklithium.tally.data.SeedRepository
import io.github.cklithium.tally.data.ShoppingRepository
import io.github.cklithium.tally.data.WeighInRepository
import io.github.cklithium.tally.data.db.TallyDatabase
import io.github.cklithium.tally.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** Manual dependency injection: one instance per process, created in [TallyApplication]. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val db: TallyDatabase by lazy { TallyDatabase.build(appContext) }
    val settings: SettingsRepository by lazy { SettingsRepository(appContext.settingsDataStore) }
    val foods: FoodRepository by lazy { FoodRepository(db, scope) }
    val diary: DiaryRepository by lazy { DiaryRepository(db) }
    val shopping: ShoppingRepository by lazy { ShoppingRepository(db) }
    val photos: PhotoStore by lazy { PhotoStore(appContext) }
    val weighIns: WeighInRepository by lazy { WeighInRepository(db, photos) }
    val seeds: SeedRepository by lazy { SeedRepository(appContext, db, settings) }
    val foodData: FoodDataUpdater by lazy { FoodDataUpdater(seeds) }
    val backup: BackupManager by lazy { BackupManager(appContext, db, settings, photos) }

    /** A deletion made on a screen that then closes; the list screen underneath offers Undo. */
    val pendingUndo = MutableStateFlow<UndoEvent?>(null)
}

class UndoEvent(val message: String, val undo: suspend () -> Unit)
