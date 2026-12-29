package com.reelforge.ai

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ResearchSource(
    val title: String,
    val extract: String,
    val url: String
)

object TopicResearcher {
    fun search(topic: String, onComplete: (Result<List<ResearchSource>>) -> Unit) {
        Thread {
            val result = runCatching {
                val query = URLEncoder.encode(topic, "UTF-8")
                val endpoint = "https://ru.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$query&gsrlimit=5&prop=extracts%7Cinfo&exintro=1&explaintext=1&inprop=url&format=json&formatversion=2"
                val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 15000
                    setRequestProperty("User-Agent", "ReelForgeAI/0.3 (Android; topic research)")
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) error("Сервис поиска ответил кодом $code")
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val root = JSONObject(body)
                    val pages = root.optJSONObject("query")?.optJSONArray("pages")
                        ?: return@runCatching emptyList<ResearchSource>()
                    (0 until pages.length()).mapNotNull { index ->
                        val page = pages.optJSONObject(index) ?: return@mapNotNull null
                        val extract = page.optString("extract").trim()
                        val title = page.optString("title").trim()
                        val link = page.optString("fullurl").trim()
                        if (title.isBlank() || link.isBlank()) null
                        else ResearchSource(title, extract.take(1100), link)
                    }.filter { it.extract.isNotBlank() }
                } finally {
                    connection.disconnect()
                }
            }
            Handler(Looper.getMainLooper()).post { onComplete(result) }
        }.start()
    }
}
