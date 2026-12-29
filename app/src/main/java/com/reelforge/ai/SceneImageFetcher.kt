package com.reelforge.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Finds public-domain / CC0 photographs for each storyboard scene.
 * Search is anchored to the user's topic first, then broadened carefully.
 */
object SceneImageFetcher {
    fun fetchForScenes(
        context: Context,
        topic: String,
        scenes: List<ReelScene>,
        progress: (Int, Int) -> Unit
    ): List<List<Bitmap>> {
        return scenes.mapIndexed { index, scene ->
            progress(index + 1, scenes.size)
            runCatching { findImages(context, topic, scene, 3) }.getOrElse { emptyList() }
        }
    }

    private fun findImages(context: Context, topic: String, scene: ReelScene, wanted: Int): List<Bitmap> {
        val cleanTopic = topic.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()
        val cleanHeading = scene.heading.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()
        val terms = listOf("$cleanTopic $cleanHeading", cleanTopic, scene.voiceover.take(100))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 3 }
            .distinct()
        val results = mutableListOf<Bitmap>()
        val seen = mutableSetOf<String>()

        for (term in terms) {
            if (results.size >= wanted) break
            val query = URLEncoder.encode(term.take(120), "UTF-8")
            val endpoint = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=$query&gsrnamespace=6&gsrlimit=24&prop=imageinfo&iiprop=url%7Cextmetadata&iiurlwidth=900&format=json&formatversion=2"
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 15000
                setRequestProperty("User-Agent", "ReelForgeAI/1.0 (Android; Wikimedia Commons image search)")
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (connection.responseCode !in 200..299) continue
                val pages = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    .optJSONObject("query")?.optJSONArray("pages") ?: continue
                for (i in 0 until pages.length()) {
                    if (results.size >= wanted) break
                    val info = pages.optJSONObject(i)?.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val metadata = info.optJSONObject("extmetadata") ?: continue
                    val license = metadata.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
                    val usage = metadata.optJSONObject("UsageTerms")?.optString("value").orEmpty()
                    val allowed = license.contains("CC0", true) ||
                        license.contains("Public domain", true) ||
                        usage.contains("Public domain", true)
                    if (!allowed) continue
                    val imageUrl = info.optString("thumburl").ifBlank { info.optString("url") }
                    if (!imageUrl.startsWith("https://") || !seen.add(imageUrl)) continue
                    val imageConnection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10000
                        readTimeout = 20000
                        setRequestProperty("User-Agent", "ReelForgeAI/1.0 (Android)")
                    }
                    try {
                        if (imageConnection.responseCode !in 200..299) continue
                        val bitmap = imageConnection.inputStream.use { BitmapFactory.decodeStream(it) }
                        if (bitmap != null) results.add(bitmap)
                    } finally {
                        imageConnection.disconnect()
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        return results
    }
}
