package io.github.cklithium.tally.data

import io.github.cklithium.tally.data.db.TallyDatabase
import io.github.cklithium.tally.data.db.WeighIn
import kotlinx.coroutines.flow.Flow

class WeighInRepository(private val db: TallyDatabase, private val photos: PhotoStore) {
    /** Oldest first. */
    val all: Flow<List<WeighIn>> = db.weighIns().observeAll()

    /** Saves the weigh-in and deletes photo files it no longer uses. */
    suspend fun save(w: WeighIn) {
        val old = db.weighIns().get(w.id)
        db.weighIns().upsert(w)
        if (old != null && old.photoFile != w.photoFile) photos.delete(old.photoFile, old.thumbFile)
    }

    suspend fun delete(w: WeighIn) {
        db.weighIns().delete(w)
        photos.delete(w.photoFile, w.thumbFile)
    }
}
