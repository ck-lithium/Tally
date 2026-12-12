package io.github.cklithium.tally.data

import io.github.cklithium.tally.BuildConfig
import io.github.cklithium.tally.data.seed.SeedFormatException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The ONLY network code in the app. Runs only when "Update food data" is tapped:
 * downloads foods.json from the latest GitHub Release, validates and merges it.
 */
class FoodDataUpdater(private val seeds: SeedRepository) {

    sealed interface Result {
        data class Updated(val added: Int, val updated: Int) : Result
        data object UpToDate : Result
        data object Offline : Result
        data class Failed(val reason: String) : Result
    }

    suspend fun update(): Result {
        val text = try {
            withContext(Dispatchers.IO) { download(BuildConfig.FOOD_DATA_URL) }
        } catch (e: IOException) {
            return Result.Offline
        } catch (e: Exception) {
            return Result.Failed(e.message ?: "Download failed")
        }
        return try {
            val r = seeds.applyDownloadedFoods(text)
            if (r.added == 0 && r.updated == 0) Result.UpToDate else Result.Updated(r.added, r.updated)
        } catch (e: SeedFormatException) {
            Result.Failed("The downloaded list was not valid, nothing changed.")
        }
    }

    private fun download(url: String): String {
        var current = URL(url)
        repeat(5) { // follow GitHub's redirects to its download host
            val c = current.openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("Accept", "application/octet-stream")
            try {
                when (val code = c.responseCode) {
                    in 300..399 -> current = URL(current, c.getHeaderField("Location") ?: throw IOException("Bad redirect"))
                    200 -> {
                        val bytes = c.inputStream.use { it.readNBytesCompat(5_000_000) }
                        return bytes.toString(Charsets.UTF_8)
                    }
                    else -> throw IllegalStateException("Server answered $code")
                }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw IllegalStateException("File too large")
        }
        return out.toByteArray()
    }
}
