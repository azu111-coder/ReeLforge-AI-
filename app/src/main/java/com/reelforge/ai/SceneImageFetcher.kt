package com.reelforge.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Finds freely reusable Public Domain / CC0 photographs on Wikimedia Commons.
 * If no eligible image is found, the renderer falls back to its designed scene artwork.
 */
object SceneImageFetcher {
    fun fetchForScenes(context: Context, scenes: List<ReelScene>, progress: (Int, Int) -> Unit): List<List<Bitmap>> {
        return scenes.mapIndexed { index, scene ->
            progress(index + 1, scenes.size)
            runCatching { findImages(context, scene, 3) }.getOrElse { emptyList() }
        }
    }

    private fun findImages(context: Context, scene: ReelScene, wanted: Int): List<Bitmap> {
        val queryText = listOf(scene.heading, scene.visual.take(90))
            .joinToString(" ").replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim().take(150)
        if (queryText.isBlank()) return emptyList()
        val query = URLEncoder.encode(queryText, "UTF-8")
        val endpoint = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=$query&gsrnamespace=6&gsrlimit=18&prop=imageinfo&iiprop=url%7Cextmetadata&iiurlwidth=1000&format=json&formatversion=2"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("User-Agent", "ReelForgeAI/0.6 (Android; Wikimedia Commons image search)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (connection.responseCode !in 200..299) return emptyList()
            val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val pages = root.optJSONObject("query")?.optJSONArray("pages") ?: return emptyList()
            val results = mutableListOf<Bitmap>()
            val seen = mutableSetOf<String>()
            for (i in 0 until pages.length()) {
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
                    setRequestProperty("User-Agent", "ReelForgeAI/0.6 (Android)")
                }
                try {
                    if (imageConnection.responseCode !in 200..299) continue
                    val bitmap = imageConnection.inputStream.use { BitmapFactory.decodeStream(it) }
                    if (bitmap != null) results.add(bitmap)
                    if (results.size >= wanted) break
                } finally {
                    imageConnection.disconnect()
                }
            }
            return results
        } finally {
            connection.disconnect()
        }
    }
}
