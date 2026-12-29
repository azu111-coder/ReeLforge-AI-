package com.reelforge.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ReelProject(
    val id: String,
    val title: String,
    val duration: String,
    val style: String,
    val updatedAt: Long,
    val scenes: List<ReelScene>,
    val sources: List<ResearchSource> = emptyList()
)

object ProjectStore {
    private const val PREFS = "reelforge_projects"
    private const val KEY = "items"

    fun load(context: Context): List<ReelProject> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                val sceneArray = item.getJSONArray("scenes")
                val scenes = (0 until sceneArray.length()).map { j ->
                    val s = sceneArray.getJSONObject(j)
                    ReelScene(s.optInt("number"), s.optString("timecode"), s.optString("heading"),
                        s.optString("voiceover"), s.optString("visual"), s.optString("caption"))
                }
                val sourceArray = item.optJSONArray("sources") ?: JSONArray()
                val sources = (0 until sourceArray.length()).map { j ->
                    val source = sourceArray.getJSONObject(j)
                    ResearchSource(source.optString("title"), source.optString("extract"), source.optString("url"))
                }
                ReelProject(item.optString("id"), item.optString("title"), item.optString("duration"),
                    item.optString("style"), item.optLong("updatedAt"), scenes, sources)
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, projects: List<ReelProject>) {
        val array = JSONArray()
        projects.forEach { project ->
            val scenes = JSONArray()
            project.scenes.forEach { scene ->
                scenes.put(JSONObject().apply {
                    put("number", scene.number); put("timecode", scene.timecode)
                    put("heading", scene.heading); put("voiceover", scene.voiceover)
                    put("visual", scene.visual); put("caption", scene.caption)
                })
            }
            val sources = JSONArray()
            project.sources.forEach { source ->
                sources.put(JSONObject().apply {
                    put("title", source.title); put("extract", source.extract); put("url", source.url)
                })
            }
            array.put(JSONObject().apply {
                put("id", project.id); put("title", project.title)
                put("duration", project.duration); put("style", project.style)
                put("updatedAt", project.updatedAt); put("scenes", scenes); put("sources", sources)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }
}
