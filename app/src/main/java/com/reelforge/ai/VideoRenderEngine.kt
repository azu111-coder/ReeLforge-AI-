package com.reelforge.ai

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Offline first-pass renderer. It creates a vertical MP4 from the prepared storyboard.
 * Scene photographs receive a slow camera move and crossfade; narration is muxed into the final MP4.
 */
object VideoRenderEngine {
    private var WIDTH = 720
    private var HEIGHT = 1280
    private const val FPS = 30
    private val main = Handler(Looper.getMainLooper())

    fun render(
        context: Context,
        title: String,
        durationLabel: String,
        scenes: List<ReelScene>,
        narrationFile: File? = null,
        onProgress: (String) -> Unit,
        onComplete: (Result<File>) -> Unit
    ) {
        Thread {
            val result = runCatching {
                require(scenes.isNotEmpty()) { "Сначала создай проект." }
                val seconds = when {
                    durationLabel.startsWith("40") -> 40
                    durationLabel.startsWith("2") -> 120
                    durationLabel.startsWith("5") -> 300
                    else -> 60
                }
                val stamp = System.currentTimeMillis()
                val output = File(context.cacheDir, "reelforge_$stamp.mp4")
                val silentVideo = File(context.cacheDir, "reelforge_${stamp}_silent.mp4")
                val musicFile = File(context.cacheDir, "reelforge_music_${stamp}.wav")
                main.post { onProgress("Ищу лицензированные видеосцены…") }
                val sceneVideos = SceneVideoFetcher.fetchForScenes(context, scenes) { done, total ->
                    main.post { onProgress("Ищу видеофрагменты: $done из $total сцен") }
                }
                main.post { onProgress("Подбираю фотографии для недостающих сцен…") }
                val sceneImages = SceneImageFetcher.fetchForScenes(context, scenes) { done, total ->
                    main.post { onProgress("Подбираю запасные планы: $done из $total сцен") }
                }
                try {
                    encode(title, scenes, sceneImages, sceneVideos, seconds, silentVideo) { done, total ->
                        main.post { onProgress("Монтаж и рендер 30 FPS: ${(done * 100 / max(1, total))}%") }
                    }
                    main.post { onProgress("Создаю оригинальную фоновую музыку…") }
                    AmbientMusicEngine.create(seconds, musicFile)
                    if (narrationFile != null && narrationFile.exists()) {
                        main.post { onProgress("Смешиваю голос диктора и музыку…") }
                        AudioMuxer.addNarrationWithMusic(silentVideo, narrationFile, musicFile, output)
                    } else {
                        check(silentVideo.renameTo(output)) { "Не удалось подготовить MP4." }
                    }
                    validateOutput(output, seconds)
                    output
                } finally {
                    sceneImages.flatten().forEach { runCatching { it.recycle() } }
                    sceneVideos.filterNotNull().forEach { runCatching { it.close() } }
                    silentVideo.delete()
                    musicFile.delete()
                    narrationFile?.delete()
                }
            }
            main.post { onComplete(result) }
        }.start()
    }

    fun saveToGallery(context: Context, source: File, onComplete: (Result<Uri>) -> Unit) {
        Thread {
            val result = runCatching {
                require(source.exists() && source.length() > 0) { "Файл видео не найден." }
                val name = "ReelForge_${System.currentTimeMillis()}.mp4"
                if (Build.VERSION.SDK_INT >= 29) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, name)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ReelForge")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Не удалось создать файл в галерее.")
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            FileInputStream(source).use { input -> input.copyTo(out) }
                        } ?: error("Не удалось открыть файл для записи.")
                        val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                        context.contentResolver.update(uri, done, null, null)
                    } catch (e: Exception) {
                        context.contentResolver.delete(uri, null, null)
                        throw e
                    }
                    uri
                } else {
                    val folder = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "ReelForge")
                    if (!folder.exists()) folder.mkdirs()
                    val target = File(folder, name)
                    FileInputStream(source).use { input -> FileOutputStream(target).use { output -> input.copyTo(output) } }
                    Uri.fromFile(target)
                }
            }
            main.post { onComplete(result) }
        }.start()
    }


    private fun validateOutput(file: File, expectedSeconds: Int) {
        val extractor = android.media.MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val videoTrack = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("В готовом MP4 нет видеодорожки.")
            val format = extractor.getTrackFormat(videoTrack)
            val width = format.getInteger(MediaFormat.KEY_WIDTH)
            val height = format.getInteger(MediaFormat.KEY_HEIGHT)
            require(width > 0 && height > 0 && height > width) { "Неверный вертикальный формат видео." }
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            require(durationUs >= (expectedSeconds - 2).coerceAtLeast(1).toLong() * 1_000_000L) {
                "Видео короче заданной длительности. Попробуй создать ролик ещё раз."
            }
            extractor.selectTrack(videoTrack)
            val sampleBuffer = ByteBuffer.allocate(1024 * 1024)
            var frameCount = 0
            while (true) {
                sampleBuffer.clear()
                if (extractor.readSampleData(sampleBuffer, 0) < 0) break
                frameCount++
                extractor.advance()
            }
            val minimumFrames = expectedSeconds * FPS - 2
            require(frameCount >= minimumFrames) {
                "Видеокодек сохранил только $frameCount кадров вместо $minimumFrames. MP4 не прошёл проверку 30 FPS."
            }
            val measuredFps = frameCount.toDouble() * 1_000_000.0 / durationUs.toDouble()
            require(measuredFps >= 29.5) { "Фактическая частота видео ниже 30 FPS: ${"%.2f".format(measuredFps)}." }
            val hasAudio = (0 until extractor.trackCount).any {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            require(hasAudio) { "В готовом MP4 отсутствует звуковая дорожка." }
        } finally {
            extractor.release()
        }
    }

    @Synchronized
    private fun encode(
        title: String,
        scenes: List<ReelScene>,
        sceneImages: List<List<Bitmap>>,
        sceneVideos: List<SceneVideoFetcher.VideoClip?>,
        seconds: Int,
        output: File,
        progress: (Int, Int) -> Unit
    ) {
        val codec = MediaCodec.createEncoderByType("video/avc")
        val info = codec.codecInfo.getCapabilitiesForType("video/avc")
        val videoCaps = info.videoCapabilities
        val supports720 = videoCaps.areSizeAndRateSupported(720, 1280, FPS.toDouble())
        val supports540 = videoCaps.areSizeAndRateSupported(540, 960, FPS.toDouble())
        when {
            supports720 -> { WIDTH = 720; HEIGHT = 1280 }
            supports540 -> { WIDTH = 540; HEIGHT = 960 }
            else -> error("Телефонный видеокодек не поддерживает вертикальное видео 9:16 при 30 FPS даже в 540p.")
        }
        val formats = info.colorFormats.toSet()
        val colorFormat = when {
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
            else -> error("Кодек телефона не поддерживает подходящий формат видео.")
        }
        val format = MediaFormat.createVideoFormat("video/avc", WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
            setInteger(MediaFormat.KEY_BIT_RATE, if (WIDTH == 720) 5_000_000 else 3_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var track = -1
        var outputDone = false
        val bufferInfo = MediaCodec.BufferInfo()
        var activeVideoFrame: Bitmap? = null
        var activeVideoScene = -1
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val totalFrames = seconds * FPS
            var frameIndex = 0

            while (frameIndex < totalFrames) {
                val inputIndex = codec.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    val image = if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) {
                        codec.getInputImage(inputIndex)
                    } else null
                    val scenePosition = frameIndex.toFloat() / totalFrames * scenes.size
                    val sceneIndex = min(scenes.lastIndex, scenePosition.toInt())
                    val sceneProgress = (scenePosition - sceneIndex).coerceIn(0f, 1f)
                    val shots = sceneImages.getOrNull(sceneIndex).orEmpty()
                    val shotPosition = sceneProgress * max(1, shots.size)
                    val shotIndex = if (shots.isEmpty()) 0 else min(shots.lastIndex, shotPosition.toInt())
                    val shotProgress = if (shots.isEmpty()) sceneProgress else (shotPosition - shotIndex).coerceIn(0f, 1f)
                    val currentPhoto = shots.getOrNull(shotIndex)
                    val nextPhoto = if (shots.isNotEmpty() && shotIndex < shots.lastIndex) {
                        shots.getOrNull(shotIndex + 1)
                    } else {
                        sceneImages.getOrNull(min(scenes.lastIndex, sceneIndex + 1))?.firstOrNull()
                    }
                    val clip = sceneVideos.getOrNull(sceneIndex)
                    if (activeVideoScene != sceneIndex) {
                        activeVideoFrame?.let { if (!it.isRecycled) it.recycle() }
                        activeVideoFrame = null
                        activeVideoScene = sceneIndex
                    }
                    if (clip != null && frameIndex % 3 == 0) {
                        activeVideoFrame?.let { if (!it.isRecycled) it.recycle() }
                        val sceneTimeUs = (sceneProgress * clip.durationUs).toLong()
                        activeVideoFrame = clip.frameAt(sceneTimeUs)
                    }
                    val visual = activeVideoFrame ?: currentPhoto
                    val frame = makeFrame(title, scenes[sceneIndex], sceneIndex, scenes.size,
                        visual, if (activeVideoFrame == null) nextPhoto else null, shotProgress)
                    if (image != null) {
                        writeImage(image, frame)
                    } else {
                        val input = codec.getInputBuffer(inputIndex) ?: error("Не удалось получить входной буфер кодека.")
                        input.clear()
                        writePackedYuv(input, frame, colorFormat)
                    }
                    codec.queueInputBuffer(inputIndex, 0, frame.packedSize, frameIndex * 1_000_000L / FPS, 0)
                    image?.close()
                    frameIndex++
                    if (frameIndex % FPS == 0 || frameIndex == totalFrames) progress(frameIndex, totalFrames)
                }

                var outputIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                while (outputIndex >= 0) {
                    val encoded = codec.getOutputBuffer(outputIndex)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) bufferInfo.size = 0
                    if (bufferInfo.size > 0 && encoded != null) {
                        if (!muxerStarted) error("Кодек не выдал формат дорожки.")
                        encoded.position(bufferInfo.offset)
                        encoded.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(track, encoded, bufferInfo)
                    }
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    codec.releaseOutputBuffer(outputIndex, false)
                    if (outputDone) break
                    outputIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                }
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
            }

            var eosQueued = false
            while (!outputDone) {
                if (!eosQueued) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, totalFrames * 1_000_000L / FPS, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosQueued = true
                    }
                }
                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            track = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outputIndex >= 0 -> {
                        val encoded = codec.getOutputBuffer(outputIndex)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) bufferInfo.size = 0
                        if (bufferInfo.size > 0 && encoded != null && muxerStarted) {
                            encoded.position(bufferInfo.offset)
                            encoded.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(track, encoded, bufferInfo)
                        }
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        codec.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            check(muxerStarted) { "Не удалось создать MP4-дорожку." }
        } finally {
            activeVideoFrame?.let { if (!it.isRecycled) it.recycle() }
            runCatching { codec.stop() }
            codec.release()
            if (muxerStarted) runCatching { muxer?.stop() }
            muxer?.release()
        }
        check(output.exists() && output.length() > 1024) { "Видео не удалось записать." }
    }

    private data class YuvFrame(val y: ByteArray, val u: ByteArray, val v: ByteArray) {
        val packedSize = WIDTH * HEIGHT * 3 / 2
    }

    private fun makeFrame(title: String, scene: ReelScene, index: Int, count: Int, photo: Bitmap?, nextPhoto: Bitmap?, progress: Float): YuvFrame {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(android.graphics.Color.rgb(13, 19, 27))
        if (photo != null && !photo.isRecycled) {
            val baseScale = max(WIDTH.toFloat() / photo.width, HEIGHT.toFloat() / photo.height)
            val zoom = 1.04f + 0.09f * progress
            val drawWidth = photo.width * baseScale * zoom
            val drawHeight = photo.height * baseScale * zoom
            val drift = if (index % 2 == 0) -1f else 1f
            val left = (WIDTH - drawWidth) / 2f + drift * progress * 28f
            val top = (HEIGHT - drawHeight) / 2f - drift * progress * 24f
            canvas.drawBitmap(photo, null, RectF(left, top, left + drawWidth, top + drawHeight), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            if (nextPhoto != null && !nextPhoto.isRecycled && progress > 0.88f) {
                val alpha = (((progress - 0.88f) / 0.12f) * 150f).toInt().coerceIn(0, 150)
                val nextScale = max(WIDTH.toFloat() / nextPhoto.width, HEIGHT.toFloat() / nextPhoto.height) * 1.04f
                val nw = nextPhoto.width * nextScale
                val nh = nextPhoto.height * nextScale
                val transitionPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
                canvas.drawBitmap(nextPhoto, null, RectF((WIDTH - nw) / 2f, (HEIGHT - nh) / 2f, (WIDTH + nw) / 2f, (HEIGHT + nh) / 2f), transitionPaint)
            }
            paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(),
                intArrayOf(0x88060A10.toInt(), 0x22060A10, 0xDD060A10.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
        } else {
            paint.shader = android.graphics.LinearGradient(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                intArrayOf(0xFF26384A.toInt(), 0xFF17242F.toInt(), 0xFF10151D.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
        paint.shader = null
        canvas.save()
        canvas.scale(WIDTH / 540f, HEIGHT / 960f)
        paint.color = 0xFFFF795C.toInt()
        canvas.drawRoundRect(RectF(38f, 55f, 502f, 64f), 5f, 5f, paint)
        paint.color = 0xFFFFB49F.toInt()
        paint.textSize = 19f
        paint.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        canvas.drawText("REELFORGE  /  ${(index + 1).toString().padStart(2, '0')} — ${count.toString().padStart(2, '0')}", 42f, 105f, paint)
        paint.color = android.graphics.Color.WHITE
        paint.textSize = 39f
        paint.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        var y = 235f
        y = drawWrapped(canvas, scene.heading.ifBlank { title }, 42f, y, 450f, paint, 49f)
        paint.color = 0xFFD4DCE5.toInt()
        paint.textSize = 25f
        paint.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        y += 38f
        y = drawWrapped(canvas, scene.visual, 42f, y, 450f, paint, 35f)
        paint.color = 0xFFFFB49F.toInt()
        paint.textSize = 29f
        paint.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        val captionTop = 735f
        canvas.drawRoundRect(RectF(30f, captionTop - 65f, 510f, 900f), 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA080D13.toInt() })
        drawWrapped(canvas, scene.caption.ifBlank { scene.heading }, 55f, captionTop, 430f, paint, 38f)
        paint.color = 0xFF9BA3AF.toInt()
        paint.textSize = 17f
        canvas.drawText("СЦЕНА ${scene.number}  •  ${scene.timecode}", 42f, 925f, paint)
        canvas.restore()
        val pixels = IntArray(WIDTH * HEIGHT)
        bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        val yy = ByteArray(WIDTH * HEIGHT)
        val uu = ByteArray(WIDTH * HEIGHT / 4)
        val vv = ByteArray(WIDTH * HEIGHT / 4)
        for (row in 0 until HEIGHT) {
            for (col in 0 until WIDTH) {
                val c = pixels[row * WIDTH + col]
                val r = (c shr 16) and 255
                val g = (c shr 8) and 255
                val b = c and 255
                yy[row * WIDTH + col] = clamp(((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte()
                if (row % 2 == 0 && col % 2 == 0) {
                    val p = (row / 2) * (WIDTH / 2) + col / 2
                    uu[p] = clamp(((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte()
                    vv[p] = clamp(((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte()
                }
            }
        }
        bitmap.recycle()
        return YuvFrame(yy, uu, vv)
    }

    private fun drawWrapped(canvas: Canvas, value: String, x: Float, startY: Float, maxWidth: Float, paint: Paint, lineHeight: Float): Float {
        var y = startY
        var line = StringBuilder()
        value.split(Regex("\\s+")).forEach { word ->
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                canvas.drawText(line.toString(), x, y, paint)
                y += lineHeight
                line = StringBuilder(word)
            } else line = StringBuilder(candidate)
        }
        if (line.isNotEmpty()) { canvas.drawText(line.toString(), x, y, paint); y += lineHeight }
        return y
    }

    private fun writeImage(image: android.media.Image, frame: YuvFrame) {
        val planes = image.planes
        val yPlane = planes[0]
        val yBuffer = yPlane.buffer
        for (row in 0 until HEIGHT) {
            val base = row * yPlane.rowStride
            for (col in 0 until WIDTH) yBuffer.put(base + col * yPlane.pixelStride, frame.y[row * WIDTH + col])
        }
        val uPlane = planes[1]; val vPlane = planes[2]
        val ub = uPlane.buffer; val vb = vPlane.buffer
        for (row in 0 until HEIGHT / 2) {
            val uBase = row * uPlane.rowStride
            val vBase = row * vPlane.rowStride
            for (col in 0 until WIDTH / 2) {
                val p = row * (WIDTH / 2) + col
                ub.put(uBase + col * uPlane.pixelStride, frame.u[p])
                vb.put(vBase + col * vPlane.pixelStride, frame.v[p])
            }
        }
    }

    private fun writePackedYuv(buffer: ByteBuffer, frame: YuvFrame, colorFormat: Int) {
        buffer.put(frame.y)
        if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) {
            buffer.put(frame.u); buffer.put(frame.v)
        } else {
            for (i in frame.u.indices) { buffer.put(frame.u[i]); buffer.put(frame.v[i]) }
        }
    }

    private fun clamp(value: Int) = min(255, max(0, value))
}
