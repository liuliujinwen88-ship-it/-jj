package com.jjchess.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class BoardSoundPlayer(context: Context) {
    private val soundPool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val readySamples = mutableSetOf<Int>()
    private val soundFiles = listOf(
        File(context.cacheDir, "jj_move.wav"),
        File(context.cacheDir, "jj_capture.wav")
    )
    private val moveSoundId: Int
    private val captureSoundId: Int
    var enabled = true

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) synchronized(readySamples) { readySamples.add(sampleId) }
        }
        soundFiles.forEachIndexed { index, file ->
            file.writeBytes(createSound(capture = index == 1))
        }
        moveSoundId = soundPool.load(soundFiles[0].absolutePath, 1)
        captureSoundId = soundPool.load(soundFiles[1].absolutePath, 1)
    }

    fun play(capture: Boolean) {
        if (!enabled) return
        val sample = if (capture) captureSoundId else moveSoundId
        val ready = synchronized(readySamples) { sample in readySamples }
        if (ready) soundPool.play(sample, 0.8f, 0.8f, 1, 0, 1f)
    }

    fun release() {
        soundPool.release()
        soundFiles.forEach(File::delete)
    }

    private fun createSound(capture: Boolean): ByteArray {
        val sampleRate = 22_050
        val durationSeconds = if (capture) 0.20 else 0.12
        val sampleCount = (sampleRate * durationSeconds).toInt()
        val pcm = ByteArrayOutputStream(sampleCount * 2)
        DataOutputStream(pcm).use { output ->
            repeat(sampleCount) { index ->
                val time = index.toDouble() / sampleRate
                val envelope = if (capture) {
                    (Math.exp(-time * 24) + 0.45 * Math.exp(-abs(time - 0.075) * 32)).coerceAtMost(1.0)
                } else {
                    Math.exp(-time * 31)
                }
                val fundamental = if (capture) 205.0 else 175.0
                val tone = sin(2.0 * Math.PI * fundamental * time) * 0.72 +
                    sin(2.0 * Math.PI * fundamental * 2.7 * time) * 0.28
                val value = (tone * envelope * Short.MAX_VALUE * 0.48).toInt()
                output.writeShort(Short.reverseBytes(value.toShort()).toInt())
            }
        }
        val audio = pcm.toByteArray()
        return ByteArrayOutputStream(audio.size + 44).also { bytes ->
            DataOutputStream(bytes).use { output ->
                output.writeBytes("RIFF")
                writeLittleEndianInt(output, audio.size + 36)
                output.writeBytes("WAVEfmt ")
                writeLittleEndianInt(output, 16)
                writeLittleEndianShort(output, 1)
                writeLittleEndianShort(output, 1)
                writeLittleEndianInt(output, sampleRate)
                writeLittleEndianInt(output, sampleRate * 2)
                writeLittleEndianShort(output, 2)
                writeLittleEndianShort(output, 16)
                output.writeBytes("data")
                writeLittleEndianInt(output, audio.size)
                output.write(audio)
            }
        }.toByteArray()
    }

    private fun writeLittleEndianInt(output: DataOutputStream, value: Int) {
        output.writeInt(Integer.reverseBytes(value))
    }

    private fun writeLittleEndianShort(output: DataOutputStream, value: Int) {
        output.writeShort(java.lang.Short.reverseBytes(value.toShort()).toInt())
    }

    private fun sin(value: Double) = kotlin.math.sin(value)
    private fun abs(value: Double) = kotlin.math.abs(value)
}
