package com.reelforge.ai

import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import java.io.File

private val Ink = Color(0xFF101216)
private val Panel = Color(0xFF1A1E25)
private val Muted = Color(0xFF9BA3AF)
private val Accent = Color(0xFFFF684A)
private enum class StudioTab { CREATE, PROJECTS, TRENDS, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ReelForgeApp() }
    }
}

@Composable
private fun ReelForgeApp() {
    val context = LocalContext.current
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember(context) { TextToSpeech(context) { status -> ttsReady = status == TextToSpeech.SUCCESS } }
    LaunchedEffect(ttsReady) { if (ttsReady) tts.setLanguage(Locale("ru")) }
    DisposableEffect(tts) { onDispose { tts.stop(); tts.shutdown() } }
    var tab by remember { mutableStateOf(StudioTab.CREATE) }
    var idea by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("60 сек") }
    var format by remember { mutableStateOf("Документальный") }
    var scenes by remember { mutableStateOf<List<ReelScene>>(emptyList()) }
    var sceneImages by remember { mutableStateOf<List<List<Bitmap>>>(emptyList()) }
    var isFindingImages by remember { mutableStateOf(false) }
    var imageProgress by remember { mutableStateOf("") }
    var generatedTopic by remember { mutableStateOf("") }
    var editingScene by remember { mutableStateOf<ReelScene?>(null) }
    var projects by remember { mutableStateOf(ProjectStore.load(context)) }
    var activeProjectId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("") }
    var researchSources by remember { mutableStateOf<List<ResearchSource>>(emptyList()) }
    var isResearching by remember { mutableStateOf(false) }
    var researchError by remember { mutableStateOf("") }
    var isRendering by remember { mutableStateOf(false) }
    var renderProgress by remember { mutableStateOf("") }
    var renderedFile by remember { mutableStateOf<File?>(null) }
    var savedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var isSavingVideo by remember { mutableStateOf(false) }
    var selectedVoiceName by remember { mutableStateOf("") }
    var isSavingNarration by remember { mutableStateOf(false) }
    var narrationSaved by remember { mutableStateOf(false) }
    val russianVoices = remember(ttsReady) {
        if (ttsReady) tts.voices?.filter { it.locale.language == "ru" }?.sortedBy { it.name } ?: emptyList()
        else emptyList()
    }
    LaunchedEffect(ttsReady, russianVoices) {
        if (ttsReady && selectedVoiceName.isBlank()) selectedVoiceName = russianVoices.firstOrNull()?.name.orEmpty()
    }

    fun persistCurrent() {
        if (scenes.isEmpty()) return
        val project = ReelProject(activeProjectId ?: UUID.randomUUID().toString(), generatedTopic,
            duration, format, System.currentTimeMillis(), scenes, researchSources)
        activeProjectId = project.id
        projects = listOf(project) + projects.filterNot { it.id == project.id }
        ProjectStore.save(context, projects)
        notice = "Проект сохранён на этом устройстве."
    }

    MaterialTheme(colorScheme = darkColorScheme(background = Ink, surface = Panel, primary = Accent,
        onBackground = Color.White, onSurface = Color.White)) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(40.dp).background(Brush.linearGradient(listOf(Accent, Color(0xFFFFA36F))), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Movie, null, tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("REELFORGE", fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                        Text("AI REELS STUDIO", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                    }
                    Text("MVP 0.12.0", color = Muted, fontSize = 10.sp)
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
                    when (tab) {
                        StudioTab.CREATE -> CreateScreen(idea, { idea = it }, duration, { duration = it },
                            format, { format = it }, scenes, sceneImages, isFindingImages, imageProgress, generatedTopic, tts, ttsReady,
                            researchSources, isResearching, researchError,
                            isRendering, renderProgress, renderedFile != null, savedVideoUri != null,
                            russianVoices.map { it.name }, selectedVoiceName,
                            isSavingNarration, narrationSaved,
                            onVoiceSelect = { selectedVoiceName = it; narrationSaved = false },
                            onSaveNarration = {
                                if (scenes.isEmpty()) notice = "Сначала создай проект."
                                else if (!ttsReady) notice = "Системный синтез речи недоступен."
                                else if (isSavingNarration) Unit
                                else {
                                    isSavingNarration = true
                                    narrationSaved = false
                                    val narration = scenes.joinToString("\n\n") { it.voiceover }
                                    VoiceNarrationEngine.createAndSave(context, tts, selectedVoiceName, narration) { result ->
                                        isSavingNarration = false
                                        result.onSuccess {
                                            narrationSaved = true
                                            notice = "Озвучка сохранена в Музыка/ReelForge."
                                        }.onFailure { error -> notice = "Не удалось создать озвучку: ${error.message ?: "ошибка"}" }
                                    }
                                }
                            },
                            onRender = {
                                if (scenes.isEmpty()) notice = "Сначала создай проект."
                                else if (!ttsReady) notice = "Синтез речи Android ещё не готов."
                                else if (selectedVoiceName.isBlank()) notice = "Выбери доступный голос диктора."
                                else {
                                    persistCurrent()
                                    isRendering = true
                                    renderedFile = null
                                    savedVideoUri = null
                                    renderProgress = "Создаю дикторскую дорожку…"
                                    val narration = scenes.joinToString("\n\n") { it.voiceover }
                                    VoiceNarrationEngine.createTemp(context, tts, selectedVoiceName, narration) { voiceResult ->
                                        voiceResult.onSuccess { narrationFile ->
                                            VideoRenderEngine.render(context, generatedTopic, duration, scenes,
                                                narrationFile = narrationFile,
                                                onProgress = { renderProgress = it }) { result ->
                                                isRendering = false
                                                result.onSuccess { file ->
                                                    renderedFile = file
                                                    notice = "Готово: видео с изображениями и голосом. Сохрани MP4 в галерею."
                                                }.onFailure { error ->
                                                    notice = "Ошибка создания видео: ${error.message ?: "неизвестная ошибка"}"
                                                }
                                            }
                                        }.onFailure { error ->
                                            isRendering = false
                                            notice = "Не удалось создать голос: ${error.message ?: "ошибка"}"
                                        }
                                    }
                                }
                            },
                            onSaveMp4 = {
                                val file = renderedFile
                                if (file != null && !isSavingVideo) {
                                    isSavingVideo = true
                                    VideoRenderEngine.saveToGallery(context, file) { result ->
                                        isSavingVideo = false
                                        result.onSuccess { uri ->
                                            savedVideoUri = uri
                                            notice = "MP4 сохранён в папку Movies/ReelForge."
                                        }.onFailure { error ->
                                            notice = "Не удалось сохранить MP4: ${error.message ?: "ошибка"}"
                                        }
                                    }
                                }
                            },
                            onPreviewVideo = {
                                renderedFile?.let { file ->
                                    runCatching {
                                        val uri = FileProvider.getUriForFile(context,
                                            "${context.packageName}.fileprovider", file)
                                        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4")
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                    }.onFailure { notice = "Не удалось открыть предпросмотр: ${it.message ?: "ошибка"}" }
                                }
                            },
                            onResearch = {
                                if (idea.isBlank()) researchError = "Сначала введи тему для поиска."
                                else {
                                    isResearching = true
                                    researchError = ""
                                    researchSources = emptyList()
                                    TopicResearcher.search(idea.trim()) { result ->
                                        isResearching = false
                                        result.onSuccess { found ->
                                            researchSources = found
                                            if (found.isEmpty()) researchError = "По этой формулировке ничего не найдено. Попробуй уточнить запрос."
                                        }.onFailure { error -> researchError = error.message ?: "Не удалось выполнить поиск." }
                                    }
                                }
                            },
                            onOpenSource = { url -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
                            onGenerate = {
                                if (idea.isBlank()) notice = "Сначала напиши тему ролика."
                                else if (isResearching || isFindingImages) notice = "Подожди, текущая подготовка ещё не завершена."
                                else {
                                    val topic = idea.trim()
                                    isResearching = true
                                    researchError = ""
                                    researchSources = emptyList()
                                    notice = "Режиссёр изучает тему и собирает материал…"
                                    TopicResearcher.search(topic) { result ->
                                        isResearching = false
                                        val foundSources = result.getOrElse { emptyList() }
                                        researchSources = foundSources
                                        val preparedScenes = ScriptEngine.create(topic, duration, format, foundSources)
                                        scenes = preparedScenes
                                        generatedTopic = topic
                                        sceneImages.flatten().forEach { bitmap -> if (!bitmap.isRecycled) bitmap.recycle() }
                                        sceneImages = emptyList()
                                        isFindingImages = true
                                        imageProgress = "Подбираю изображения к сценам…"
                                        Thread {
                                            val foundImages = SceneImageFetcher.fetchForScenes(context, topic, preparedScenes) { done, total ->
                                                Handler(Looper.getMainLooper()).post { imageProgress = "Подбираю изображения: $done из $total сцен" }
                                            }
                                            Handler(Looper.getMainLooper()).post {
                                                sceneImages = foundImages
                                                isFindingImages = false
                                                val imageCount = foundImages.sumOf { it.size }
                                                imageProgress = if (imageCount > 0) "Подобрано изображений: $imageCount" else "Открытые изображения не найдены; в монтаже будет использована графика."
                                                val project = ReelProject(UUID.randomUUID().toString(), topic,
                                                    duration, format, System.currentTimeMillis(), preparedScenes, foundSources)
                                                activeProjectId = project.id
                                                val updatedProjects = listOf(project) + projects.filterNot { it.id == project.id }
                                                projects = updatedProjects
                                                ProjectStore.save(context, updatedProjects)
                                                renderedFile = null
                                                savedVideoUri = null
                                                notice = if (foundSources.isNotEmpty()) "Сценарий собран по найденным материалам, иллюстрации подобраны, проект сохранён." else "Не удалось получить справочные материалы. Создан черновой сценарий; проверь факты перед публикацией."
                                            }
                                        }.start()
                                    }
                                }
                            },
                            onEdit = { editingScene = it },
                            onSave = { persistCurrent() },
                            onExport = {
                                val scriptText = buildString {
                                    appendLine("REELFORGE — $generatedTopic")
                                    appendLine("Формат: $format • Длительность: $duration")
                                    scenes.forEach { s ->
                                        appendLine("\n${s.timecode} | ${s.heading}")
                                        appendLine("ДИКТОР: ${s.voiceover}")
                                        appendLine("КАДР: ${s.visual}")
                                        appendLine("ТИТР: ${s.caption}")
                                    }
                                    if (researchSources.isNotEmpty()) {
                                        appendLine("\nИСТОЧНИКИ ДЛЯ ПОДГОТОВКИ")
                                        researchSources.forEachIndexed { index, source ->
                                            appendLine("${index + 1}. ${source.title}")
                                            appendLine(source.url)
                                            appendLine(source.extract)
                                        }
                                        appendLine("Материалы Википедии распространяются по лицензии CC BY-SA. Проверь условия повторного использования.")
                                    }
                                }
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Сценарий ReelForge: $generatedTopic")
                                    putExtra(Intent.EXTRA_TEXT, scriptText)
                                }
                                context.startActivity(Intent.createChooser(send, "Экспорт сценария"))
                            })
                        StudioTab.PROJECTS -> ProjectsScreen(projects, onOpen = { p ->
                            generatedTopic = p.title; idea = p.title; duration = p.duration; format = p.style
                            scenes = p.scenes; researchSources = p.sources; activeProjectId = p.id; tab = StudioTab.CREATE
                        }, onDelete = { p ->
                            projects = projects.filterNot { it.id == p.id }
                            ProjectStore.save(context, projects)
                        })
                        StudioTab.TRENDS -> TrendsScreen { idea = it; tab = StudioTab.CREATE }
                        StudioTab.SETTINGS -> SettingsScreen()
                    }
                    if (notice.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(notice, color = Color(0xFFFFB49F), fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(22.dp))
                }
                NavigationBar(containerColor = Color(0xFF171B21), contentColor = Color.White) {
                    NavigationBarItem(tab == StudioTab.CREATE, { tab = StudioTab.CREATE }, icon = { Icon(Icons.Default.AutoAwesome, null) }, label = { Text("Создать") })
                    NavigationBarItem(tab == StudioTab.PROJECTS, { tab = StudioTab.PROJECTS }, icon = { Icon(Icons.Default.FolderOpen, null) }, label = { Text("Проекты") })
                    NavigationBarItem(tab == StudioTab.TRENDS, { tab = StudioTab.TRENDS }, icon = { Icon(Icons.Default.TrendingUp, null) }, label = { Text("Тренды") })
                    NavigationBarItem(tab == StudioTab.SETTINGS, { tab = StudioTab.SETTINGS }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Настройки") })
                }
            }
        }
        editingScene?.let { scene ->
            SceneEditorDialog(scene, onDismiss = { editingScene = null }, onSave = { updated ->
                scenes = scenes.map { if (it.number == updated.number) updated else it }
                editingScene = null
                notice = "Сцена изменена. Сохрани проект, чтобы изменения не потерялись."
            })
        }
    }
}

@Composable
private fun CreateScreen(
    idea: String, onIdea: (String) -> Unit, duration: String, onDuration: (String) -> Unit,
    format: String, onFormat: (String) -> Unit, scenes: List<ReelScene>, sceneImages: List<List<Bitmap>>,
    isFindingImages: Boolean, imageProgress: String, topic: String,
    tts: TextToSpeech, ttsReady: Boolean,
    researchSources: List<ResearchSource>, isResearching: Boolean, researchError: String,
    isRendering: Boolean, renderProgress: String, hasRenderedFile: Boolean, hasSavedVideo: Boolean,
    voiceNames: List<String>, selectedVoiceName: String, isSavingNarration: Boolean, narrationSaved: Boolean,
    onVoiceSelect: (String) -> Unit, onSaveNarration: () -> Unit,
    onRender: () -> Unit, onSaveMp4: () -> Unit, onPreviewVideo: () -> Unit,
    onResearch: () -> Unit, onOpenSource: (String) -> Unit,
    onGenerate: () -> Unit, onEdit: (ReelScene) -> Unit, onSave: () -> Unit, onExport: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Box(Modifier.fillMaxWidth().height(150.dp).background(
            Brush.linearGradient(listOf(Color(0xFF352C43), Color(0xFF172D3B), Color(0xFF111820))),
            RoundedCornerShape(23.dp)).border(1.dp, Color.White.copy(alpha = .08f), RoundedCornerShape(23.dp)).padding(18.dp)) {
            Column(Modifier.align(Alignment.BottomStart)) {
                Text("ОТ ИДЕИ ДО REELS", color = Color(0xFFFFB49F), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Spacer(Modifier.height(7.dp))
                Text("Твоя Reels-студия", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text("Сценарий • Кадры • Голос • Монтаж", color = Color.White.copy(alpha = .72f), fontSize = 11.sp)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("ИДЕЯ РОЛИКА")
            OutlinedTextField(idea, onIdea, modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp),
                placeholder = { Text("Например: что скрывается подо льдом Европы — спутника Юпитера?") },
                shape = RoundedCornerShape(17.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Color(0xFF343B45),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Accent,
                    focusedPlaceholderColor = Muted, unfocusedPlaceholderColor = Muted))
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("ДЛИТЕЛЬНОСТЬ")
            ChoiceRow(listOf("40 сек", "60 сек", "2 мин", "5 мин"), duration, onDuration)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("СТИЛЬ")
            ChoiceRow(listOf("Документальный", "История", "Фантастика"), format, onFormat)
        }
        Button(onClick = onGenerate, modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(8.dp))
            Text("СОЗДАТЬ ПРОЕКТ", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
        OutlinedButton(onClick = onResearch, modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(15.dp), enabled = !isResearching) {
            if (isResearching) {
                CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(9.dp))
                Text("ИЩУ ИСТОЧНИКИ…")
            } else {
                Text("ИССЛЕДОВАТЬ ТЕМУ")
            }
        }
        if (researchError.isNotBlank()) {
            Text(researchError, color = Color(0xFFFFB49F), fontSize = 11.sp)
        }
        if (researchSources.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SectionLabel("НАЙДЕННЫЕ МАТЕРИАЛЫ • WIKIPEDIA")
                Text("Справочные материалы для старта. Проверяй важные утверждения по независимым источникам. Текст Википедии доступен по лицензии CC BY-SA; авторство и история правок — на странице источника.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                researchSources.forEach { source ->
                    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(13.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(source.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(source.extract.ifBlank { "Краткое описание отсутствует." }, color = Color(0xFFD0D5DD), fontSize = 11.sp, lineHeight = 16.sp)
                        TextButton(onClick = { onOpenSource(source.url) }, contentPadding = PaddingValues(0.dp)) {
                            Text("Открыть источник ↗", color = Accent, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        if (scenes.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { SectionLabel("РАСКАДРОВКА"); Text(topic, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                Text("${scenes.size} сцен", color = Muted, fontSize = 11.sp)
            }
            Text("Иллюстрации подбираются к каждой сцене из открытых коллекций. Это бесплатный поиск фотографий, а не платная нейросетевая генерация.", color = Muted, fontSize = 11.sp)
            if (isFindingImages || imageProgress.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isFindingImages) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Accent)
                    Text(imageProgress, color = if (isFindingImages) Accent else Muted, fontSize = 11.sp)
                }
            }
            scenes.forEach { scene -> SceneCard(scene, sceneImages.getOrNull(scene.number - 1).orEmpty(), tts, ttsReady) { onEdit(scene) } }
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SectionLabel("ГОЛОС ДИКТОРА")
                if (voiceNames.isEmpty()) {
                    Text("Русские голоса не найдены. Проверь установленные голоса в настройках синтеза речи Android.", color = Muted, fontSize = 11.sp)
                } else {
                    Text("Выбери установленный голос. Доступность и качество зависят от движка речи телефона.", color = Muted, fontSize = 11.sp)
                    ChoiceRow(voiceNames, selectedVoiceName, onVoiceSelect)
                    OutlinedButton(onClick = {
                        val sample = "Привет! Это пример голоса для твоего ролика."
                        tts.voices?.firstOrNull { it.name == selectedVoiceName }?.let { tts.voice = it }
                        tts.speak(sample, TextToSpeech.QUEUE_FLUSH, null, "reelforge_voice_sample")
                    }, modifier = Modifier.fillMaxWidth(), enabled = ttsReady && selectedVoiceName.isNotBlank()) {
                        Text("ПРОСЛУШАТЬ ВЫБРАННЫЙ ГОЛОС")
                    }
                }
                Button(onClick = onSaveNarration, modifier = Modifier.fillMaxWidth(),
                    enabled = !isSavingNarration && ttsReady && scenes.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                    if (isSavingNarration) CircularProgressIndicator(Modifier.size(17.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text(if (narrationSaved) "ОЗВУЧКА СОХРАНЕНА — СОЗДАТЬ ЕЩЁ РАЗ" else "СОЗДАТЬ И СОХРАНИТЬ ОЗВУЧКУ")
                }
                Text("Выбранный голос можно сохранить отдельно. При создании видео дикторская дорожка автоматически встраивается в MP4.", color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
            }
            Button(onClick = onRender, modifier = Modifier.fillMaxWidth().height(54.dp), enabled = !isRendering, shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                if (isRendering) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(9.dp))
                    Text(renderProgress)
                } else {
                    Icon(Icons.Default.Movie, null)
                    Spacer(Modifier.width(8.dp))
                    Text("СОЗДАТЬ ВИДЕО", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
            }
            if (hasRenderedFile) {
                Text("Вертикальный MP4 9:16 · 720p · 30 кадров/с · несколько визуальных планов на сцену · плавные переходы · титры и голос внутри видео.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                OutlinedButton(onClick = onPreviewVideo, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
                    Text("ПРЕДПРОСМОТР ВИДЕО")
                }
                if (!hasSavedVideo) {
                    Button(onClick = onSaveMp4, modifier = Modifier.fillMaxWidth().height(50.dp), enabled = true, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                        Text("СОХРАНИТЬ MP4 В ГАЛЕРЕЮ")
                    }
                } else {
                    Text("MP4 уже сохранён в Movies/ReelForge.", color = Accent, fontSize = 11.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSave, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) { Text("Сохранить проект") }
                Button(onClick = onExport, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Экспорт текста") }
            }
        }
    }
}

@Composable
private fun SectionLabel(value: String) {
    Text(value, fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
}

@Composable
private fun ChoiceRow(items: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items.forEach { item -> FilterChip(selected == item, { onSelect(item) }, label = { Text(item, fontSize = 11.sp) }) }
    }
}

@Composable
private fun SceneCard(scene: ReelScene, images: List<Bitmap>, tts: TextToSpeech, ttsReady: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp))
        .border(1.dp, Color.White.copy(alpha = .06f), RoundedCornerShape(17.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("СЦЕНА ${scene.number}", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f)); Text(scene.timecode, color = Muted, fontSize = 10.sp)
        }
        Text(scene.heading, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        if (images.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                images.forEachIndexed { index, bitmap ->
                    if (!bitmap.isRecycled) Image(bitmap.asImageBitmap(), contentDescription = "Иллюстрация к сцене " + scene.number,
                        modifier = Modifier.width(178.dp).height(190.dp), contentScale = ContentScale.Crop)
                }
            }
        }
        Text(scene.voiceover, fontSize = 12.sp, lineHeight = 18.sp)
        Text("КАДР: ${scene.visual}", color = Color(0xFFD0D5DD), fontSize = 11.sp, lineHeight = 16.sp)
        Text("ТИТР: ${scene.caption}", color = Color(0xFFFFB49F), fontSize = 10.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { if (ttsReady) tts.speak(scene.voiceover, TextToSpeech.QUEUE_FLUSH, null, "reelforge_scene_${scene.number}") },
                enabled = ttsReady,
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(if (ttsReady) "Прослушать голос" else "Голос недоступен", color = Accent, fontSize = 11.sp)
            }
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp)) {
                Text("Изменить", color = Accent, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun SceneEditorDialog(scene: ReelScene, onDismiss: () -> Unit, onSave: (ReelScene) -> Unit) {
    var heading by remember(scene.number) { mutableStateOf(scene.heading) }
    var voice by remember(scene.number) { mutableStateOf(scene.voiceover) }
    var visual by remember(scene.number) { mutableStateOf(scene.visual) }
    var caption by remember(scene.number) { mutableStateOf(scene.caption) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Редактировать сцену ${scene.number}") },
        text = {
            Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(heading, { heading = it }, label = { Text("Название сцены") })
                OutlinedTextField(voice, { voice = it }, label = { Text("Текст диктора") }, minLines = 3)
                OutlinedTextField(visual, { visual = it }, label = { Text("Описание кадра") }, minLines = 3)
                OutlinedTextField(caption, { caption = it }, label = { Text("Экранный титр") })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(scene.copy(heading = heading, voiceover = voice, visual = visual, caption = caption)) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }, containerColor = Panel)
}

@Composable
private fun ProjectsScreen(projects: List<ReelProject>, onOpen: (ReelProject) -> Unit, onDelete: (ReelProject) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("МОИ ПРОЕКТЫ", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Проекты хранятся локально на телефоне.", color = Muted, fontSize = 12.sp)
        if (projects.isEmpty()) EmptyPanel("Пока нет сохранённых проектов", "Создай сценарий и нажми «Сохранить».")
        projects.forEach { project ->
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(project.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("${project.style} • ${project.duration} • ${project.scenes.size} сцен", color = Muted, fontSize = 11.sp)
                Row {
                    TextButton(onClick = { onOpen(project) }) { Text("Открыть", color = Accent) }
                    TextButton(onClick = { onDelete(project) }) { Text("Удалить", color = Color(0xFFFF9A8B)) }
                }
            }
        }
    }
}

@Composable
private fun TrendsScreen(onUseIdea: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("TREND RADAR", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Источники статистики Instagram пока не подключены. Это направления для идей, а не реальные тренды или измеренные просмотры.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
        listOf("Космос и новые открытия" to "Научные миссии, экзопланеты, загадки Вселенной",
            "Истории, о которых забыли" to "Необычные исторические сюжеты",
            "Технологии будущего" to "Роботы, ИИ и новые материалы").forEach { (title, description) ->
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(title, fontWeight = FontWeight.Bold); Text(description, color = Muted, fontSize = 11.sp)
                TextButton(onClick = { onUseIdea(title) }, contentPadding = PaddingValues(0.dp)) { Text("Использовать идею", color = Accent) }
            }
        }
    }
}

@Composable
private fun SettingsScreen() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("НАСТРОЙКИ", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        EmptyPanel("Локальная обработка", "Проекты сохраняются на устройстве. Платные API не подключены.")
        EmptyPanel("Голос", "Уже доступно прослушивание текста сцен через системный Android TextToSpeech. Сохранение озвучки в аудиофайл и музыкальные дорожки ещё не реализованы.")
        EmptyPanel("Формат видео", "Вертикальный MP4 9:16 при 30 FPS (до 720p; автоматический переход на 540p при ограничениях кодека телефона). Монтаж использует открытые видеоматериалы Wikimedia Commons (CC0/Public Domain), фотографии как запасной вариант, голос и оригинальную фоновую музыку.")
    }
}

@Composable
private fun EmptyPanel(title: String, description: String) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontWeight = FontWeight.Bold); Text(description, color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
    }
}
