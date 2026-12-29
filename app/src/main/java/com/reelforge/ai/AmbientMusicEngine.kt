package com.reelforge.ai

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * Creates an original, royalty-free ambient instrumental bed locally.
 * No online music service, account, API key or bundled copyrighted recording is used.
 */
object AmbientMusicEngine {
    fun create(durationSeconds: Int, output: File, sampleRate: Int = 44100) {
        val frames = durationSeconds.coerceAtLeast(1) * sampleRate
        val channels = 2
        val dataSize = frames * channels * 2
        FileOutputStream(output).use { stream ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII)); header.putInt(36 + dataSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII)); header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16); header.putShort(1); header.putShort(channels.toShort())
            header.putInt(sampleRate); header.putInt(sampleRate * channels * 2)
            header.putShort((channels * 2).toShort()); header.putShort(16)
            header.put("data".toByteArray(Charsets.US_ASCII)); header.putInt(dataSize)
            stream.write(header.array())
            val chunkFrames = 4096
            val buffer = ByteBuffer.allocate(chunkFrames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
            var start = 0
            while (start < frames) {
                buffer.clear()
                val count = minOf(chunkFrames, frames - start)
                for (i in 0 until count) {
                    val t = (start + i).toDouble() / sampleRate
                    val chord = when ((t / 8.0).toInt() % 4) {
                        0 -> doubleArrayOf(130.81, 164.81, 196.00, 246.94)
                        1 -> doubleArrayOf(110.00, 130.81, 164.81, 196.00)
                        2 -> doubleArrayOf(87.31, 110.00, 130.81, 174.61)
                        else -> doubleArrayOf(98.00, 123.47, 146.83, 196.00)
                    }
                    val fadeIn = (t / 2.0).coerceIn(0.0, 1.0)
                    val fadeOut = ((durationSeconds - t) / 2.5).coerceIn(0.0, 1.0)
                    val envelope = minOf(fadeIn, fadeOut)
                    val pad = chord.indices.sumOf { k ->
                        sin(2.0 * PI * chord[k] * t + k * 0.31) * (0.32 / (k + 1))
                    }
                    val shimmer = sin(2.0 * PI * (chord[1] * 2.0) * t) * 0.055 +
                        sin(2.0 * PI * (chord[2] * 1.5) * t) * 0.035
                    val pulse = 0.92 + 0.08 * sin(2.0 * PI * 0.18 * t)
                    val sample = ((pad + shimmer) * envelope * pulse * 4100.0).toInt().coerceIn(-32768, 32767)
                    val left = (sample * (0.92 + 0.08 * sin(2.0 * PI * 0.07 * t))).toInt()
                    val right = (sample * (0.92 + 0.08 * sin(2.0 * PI * 0.09 * t + 0.8))).toInt()
                    buffer.putShort(left.toShort()); buffer.putShort(right.toShort())
                }
                stream.write(buffer.array(), 0, buffer.position())
                start += count
            }
        }
    }
}
