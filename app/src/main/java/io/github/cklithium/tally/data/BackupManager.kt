package io.github.cklithium.tally.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import io.github.cklithium.tally.data.db.BatchCook
import io.github.cklithium.tally.data.db.Food
import io.github.cklithium.tally.data.db.LogEntry
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.data.db.Recipe
import io.github.cklithium.tally.data.db.ShoppingBought
import io.github.cklithium.tally.data.db.ShoppingPick
import io.github.cklithium.tally.data.db.TallyDatabase
import io.github.cklithium.tally.data.db.WeekTemplate
import io.github.cklithium.tally.data.db.WeighIn
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupData(
    val format: Int = 1,
    val exportedAt: Long,
    val settings: AppSettings,
    val foods: List<Food>,
    val recipes: List<Recipe>,
    val log: List<LogEntry>,
    val plan: List<PlanItem>,
    val templates: List<WeekTemplate>,
    val weighIns: List<WeighIn>,
    val batches: List<BatchCook> = emptyList(), // absent in backups made before 0.2.0
    val shoppingPicks: List<ShoppingPick> = emptyList(), // absent, like the next one, up to 0.2.0
    val shoppingBought: List<ShoppingBought> = emptyList(),
)

/** One .zip with data.json and photos/, written and read through the Storage Access Framework. */
class BackupManager(
    private val context: Context,
    private val db: TallyDatabase,
    private val settings: SettingsRepository,
    private val photos: PhotoStore,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    data class Summary(val logEntries: Int, val recipes: Int, val weighIns: Int, val photos: Int)

    suspend fun export(uri: Uri): Summary = withContext(Dispatchers.IO) {
        val data = db.withTransaction {
            BackupData(
                exportedAt = System.currentTimeMillis(), settings = settings.current(),
                foods = db.foods().getAll(), recipes = db.recipes().getAll(), log = db.log().getAll(),
                plan = db.plan().getAll(), templates = db.templates().getAll(), weighIns = db.weighIns().getAll(),
                batches = db.batches().getAll(),
                shoppingPicks = db.shopping().getPicks(), shoppingBought = db.shopping().getBought(),
            )
        }
        val photoNames = data.weighIns.flatMap { listOfNotNull(it.photoFile, it.thumbFile) }.filter { photos.file(it).exists() }
        context.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
            ZipOutputStream(out.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(DATA))
                zip.write(json.encodeToString(data).toByteArray())
                zip.closeEntry()
                photoNames.forEach { name ->
                    zip.putNextEntry(ZipEntry("photos/$name"))
                    photos.file(name).inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        settings.setLastBackupAt(System.currentTimeMillis())
        Summary(data.log.size, data.recipes.size, data.weighIns.size, photoNames.size)
    }

    /** Replace all data with the backup. Nothing changes unless the whole file reads correctly. */
    suspend fun import(uri: Uri): Summary = withContext(Dispatchers.IO) {
        val staging = File(context.cacheDir, "import").apply { deleteRecursively(); mkdirs() }
        try {
            var data: BackupData? = null
            context.contentResolver.openInputStream(uri)!!.use { input ->
                ZipInputStream(input.buffered()).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        when {
                            e.isDirectory -> Unit
                            e.name == DATA -> data = json.decodeFromString<BackupData>(zip.readBytes().toString(Charsets.UTF_8))
                            e.name.startsWith("photos/") && PhotoStore.isSafeName(e.name.removePrefix("photos/")) ->
                                File(staging, e.name.removePrefix("photos/")).outputStream().use { zip.copyTo(it) }
                            else -> Unit // ignore anything unexpected
                        }
                    }
                }
            }
            val d = data ?: throw IllegalArgumentException("This file is not a Tally backup (no data.json).")
            db.withTransaction {
                db.log().deleteAll(); db.plan().deleteAll(); db.templates().deleteAll()
                db.weighIns().deleteAll(); db.recipes().deleteAll(); db.foods().deleteAll(); db.batches().deleteAll()
                db.shopping().deleteAllPicks(); db.shopping().deleteAllBought()
                db.foods().upsertAll(d.foods); db.recipes().upsertAll(d.recipes)
                db.log().upsertAll(d.log); db.plan().upsertAll(d.plan)
                db.templates().upsertAll(d.templates); db.weighIns().upsertAll(d.weighIns)
                db.batches().upsertAll(d.batches)
                db.shopping().upsertPicks(d.shoppingPicks); db.shopping().upsertAllBought(d.shoppingBought)
            }
            photos.dir.listFiles()?.forEach { it.delete() }
            staging.listFiles()?.forEach { it.copyTo(photos.file(it.name), overwrite = true) }
            settings.restore(d.settings)
            Summary(d.log.size, d.recipes.size, d.weighIns.size, staging.listFiles()?.size ?: 0)
        } finally {
            staging.deleteRecursively()
        }
    }

    private companion object {
        const val DATA = "data.json"
    }
}
