package com.reelforge.ai

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadata
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File

/**
 * Creates an offline narration file with the Android TTS engine and stores it in Music/ReelForge.
 * The resulting WAV is intentionally separate from the MP4 until audio muxing is implemented.
 */
object VoiceNarrationEngine {
    private val main = Handler(Looper.getMainLooper())

    fun createTemp(
        context: Context,
        tts: TextToSpeech,
        voiceName: String,
        text: String,
        onComplete: (Result<File>) -> Unit
    ) {
        val output = File(context.cacheDir, "reelforge_voice_for_video_${System.currentTimeMillis()}.wav")
        val utteranceId = "reelforge_video_voice_${System.currentTimeMillis()}"
        val voice = tts.voices?.firstOrNull { it.name == voiceName && it.locale.language == "ru" }
        if (voice != null) tts.voice = voice
        else {
            val languageResult = tts.setLanguage(java.util.Locale("ru"))
            if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                onComplete(Result.failure(IllegalStateException("На устройстве нет русского голоса.")))
                return
            }
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) {
                if (id != utteranceId) return
                val result = runCatching {
                    require(output.exists() && output.length() > 44) { "Не удалось создать файл голоса." }
                    output
                }
                main.post { onComplete(result) }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId) {
                    output.delete()
                    main.post { onComplete(Result.failure(IllegalStateException("Синтез речи завершился с ошибкой."))) }
                }
            }
            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId) {
                    output.delete()
                    main.post { onComplete(Result.failure(IllegalStateException("Ошибка синтеза речи: код $errorCode"))) }
                }
            }
        })
        if (tts.synthesizeToFile(text, android.os.Bundle(), output, utteranceId) != TextToSpeech.SUCCESS) {
            output.delete()
            onComplete(Result.failure(IllegalStateException("Не удалось запустить синтез речи.")))
        }
    }

    fun createAndSave(
        context: Context,
        tts: TextToSpeech,
        voiceName: String,
        text: String,
        onComplete: (Result<Uri>) -> Unit
    ) {
        val output = File(context.cacheDir, "reelforge_narration_${System.currentTimeMillis()}.wav")
        val utteranceId = "reelforge_narration_${System.currentTimeMillis()}"
        val voice = tts.voices?.firstOrNull { it.name == voiceName && it.locale.language == "ru" }
        if (voice != null) tts.voice = voice
        else {
            val languageResult = tts.setLanguage(java.util.Locale("ru"))
            if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                onComplete(Result.failure(IllegalStateException("На устройстве нет русского голоса.")))
                return
            }
        }

        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit

            override fun onDone(id: String?) {
                if (id != utteranceId) return
                Thread {
                    val result = runCatching { saveAudio(context, output) }
                    output.delete()
                    main.post { onComplete(result) }
                }.start()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId) {
                    output.delete()
                    main.post { onComplete(Result.failure(IllegalStateException("Синтез речи завершился с ошибкой."))) }
                }
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId) {
                    output.delete()
                    main.post { onComplete(Result.failure(IllegalStateException("Ошибка синтеза речи: код $errorCode"))) }
                }
            }
        })

        val result = tts.synthesizeToFile(text, android.os.Bundle(), output, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            output.delete()
            onComplete(Result.failure(IllegalStateException("Не удалось запустить синтез речи.")))
        }
    }

    private fun saveAudio(context: Context, source: File): Uri {
        require(source.exists() && source.length() > 44) { "Файл озвучки пустой." }
        val name = "ReelForge_voice_${System.currentTimeMillis()}.wav"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/ReelForge")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Не удалось создать аудиофайл в памяти телефона.")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Не удалось открыть аудиофайл для записи.")
                val ready = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                context.contentResolver.update(uri, ready, null, null)
                return uri
            } catch (error: Exception) {
                context.contentResolver.delete(uri, null, null)
                throw error
            }
        }
        val folder = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "ReelForge")
        if (!folder.exists()) check(folder.mkdirs()) { "Не удалось создать папку для озвучки." }
        val target = File(folder, name)
        source.copyTo(target, overwrite = true)
        return Uri.fromFile(target)
    }
}
