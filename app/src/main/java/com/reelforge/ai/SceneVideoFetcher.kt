package com.reelforge.ai

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Log
import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Finds short, freely reusable moving footage on Wikimedia Commons.
 * Only CC0/Public Domain files are accepted automatically.
 */
object SceneVideoFetcher {
    class VideoClip internal constructor(
        private val retriever: MediaMetadataRetriever,
        val durationUs: Long,
        val file: File
    ) : AutoCloseable {
        fun frameAt(timeUs: Long): Bitmap? {
            val safeTime = timeUs.coerceIn(0L, (durationUs - 1).coerceAtLeast(0L))
            return runCatching {
                retriever.getFrameAtTime(safeTime, MediaMetadataRetriever.OPTION_CLOSEST)
            }.getOrNull()
        }
        override fun close() {
            runCatching { retriever.release() }
            runCatching { file.delete() }
        }
    }

    fun fetchForScenes(context: Context, scenes: List<ReelScene>, progress: (Int, Int) -> Unit): List<VideoClip?> {
        return scenes.mapIndexed { index, scene ->
            progress(index + 1, scenes.size)
            runCatching { findClip(context, scene, index) }.getOrNull()
        }
    }

    private fun findClip(context: Context, scene: ReelScene, index: Int): VideoClip? {
        val queryText = listOf(scene.visual.take(100), scene.heading)
            .joinToString(" ").replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim().take(140)
        if (queryText.isBlank()) return null
        val query = URLEncoder.encode(queryText, "UTF-8")
        val endpoint = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=$query&gsrnamespace=6&gsrlimit=12&prop=imageinfo&iiprop=url%7Cextmetadata%7Cmediatype&format=json&formatversion=2"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 15000
            setRequestProperty("User-Agent", "ReelForgeAI/1.0 (Android; Wikimedia Commons video search)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (connection.responseCode !in 200..299) return null
            val pages = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                .optJSONObject("query")?.optJSONArray("pages") ?: return null
            for (i in 0 until pages.length()) {
                val page = pages.optJSONObject(i) ?: continue
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val mediaType = info.optString("mediatype")
                val sourceUrl = info.optString("url")
                val title = page.optString("title").lowercase()
                if (!(mediaType.equals("VIDEO", true) || title.endsWith(".webm") || title.endsWith(".ogv"))) continue
                if (!(sourceUrl.lowercase().endsWith(".webm") || sourceUrl.lowercase().endsWith(".ogv"))) continue
                val meta = info.optJSONObject("extmetadata") ?: continue
                val license = meta.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
                val usage = meta.optJSONObject("UsageTerms")?.optString("value").orEmpty()
                val allowed = license.contains("CC0", true) ||
                    license.contains("Public domain", true) || usage.contains("Public domain", true)
                if (!allowed) continue
                val file = File(context.cacheDir, "reelforge_clip_${index}_${System.currentTimeMillis()}.webm")
                if (!download(sourceUrl, file)) { file.delete(); continue }
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (durationMs < 1200L) { retriever.release(); file.delete(); continue }
                    return VideoClip(retriever, durationMs * 1000L, file)
                } catch (_: Exception) {
                    runCatching { retriever.release() }; file.delete()
                }
            }
            return null
        } finally { connection.disconnect() }
    }

    private fun download(url: String, target: File): Boolean {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000; readTimeout = 30000
            setRequestProperty("User-Agent", "ReelForgeAI/1.0 (Android)")
        }
        try {
            if (connection.responseCode !in 200..299) return false
            val length = connection.contentLengthLong
            if (length > 30L * 1024L * 1024L) return false
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > 30L * 1024L * 1024L) return false
                        output.write(buffer, 0, read)
                    }
                }
            }
            return target.exists() && target.length() > 16_000
        } catch (_: Exception) {
            return false
        } finally { connection.disconnect() }
    }
}
