package io.github.cklithium.tally.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Progress photos in the app's private filesDir/photos. Room stores only the file names. */
class PhotoStore(private val context: Context) {
    val dir: File = File(context.filesDir, "photos").apply { mkdirs() }

    fun file(name: String): File = File(dir, name)

    data class Saved(val photo: String, val thumb: String)

    /** A fresh content Uri for the camera app to write into (no camera permission needed). */
    fun newCameraUri(): Uri {
        val camDir = File(context.cacheDir, "camera").apply { mkdirs() }
        camDir.listFiles()?.forEach { it.delete() }
        val f = File(camDir, "capture-${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    }

    /** Decode, fix EXIF rotation, write a JPEG (max 1280 px long edge, q80) and a 128 px square thumbnail. */
    suspend fun import(uri: Uri): Saved = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Not an image" }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Could not read image")

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val upright = applyOrientation(decoded, orientation)
        val scale = min(1f, MAX_EDGE.toFloat() / max(upright.width, upright.height))
        val photo = if (scale < 1f) {
            Bitmap.createScaledBitmap(upright, (upright.width * scale).roundToInt(), (upright.height * scale).roundToInt(), true)
        } else upright

        val side = min(photo.width, photo.height)
        val square = Bitmap.createBitmap(photo, (photo.width - side) / 2, (photo.height - side) / 2, side, side)
        val thumb = Bitmap.createScaledBitmap(square, THUMB, THUMB, true)

        val id = UUID.randomUUID().toString()
        val saved = Saved("$id.jpg", "${id}_t.jpg")
        file(saved.photo).outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        file(saved.thumb).outputStream().use { thumb.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        saved
    }

    fun delete(vararg names: String?) {
        names.filterNotNull().forEach { file(it).delete() }
    }

    private fun applyOrientation(b: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return b
        }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }

    companion object {
        const val MAX_EDGE = 1280
        const val THUMB = 128
        private val SAFE_NAME = Regex("[A-Za-z0-9._-]+")
        fun isSafeName(name: String) = name.matches(SAFE_NAME) && name != "." && name != ".."
    }
}
