package com.meucifra.app.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

fun generatePluckedPcm(
    frequencyHz: Double,
    durationSec: Double = 2.5,
    sampleRate: Int = 44100
): ShortArray {
    val totalSamples = (durationSec * sampleRate).toInt().coerceAtLeast(0)
    if (totalSamples == 0) return ShortArray(0)

    val fadeInSamples = (0.010 * sampleRate).toInt().coerceAtLeast(1)
    val fadeOutSamples = (0.020 * sampleRate).toInt().coerceAtLeast(1)
    val maxAmplitude = 0.8 * Short.MAX_VALUE
    val twoPi = 2.0 * PI

    return ShortArray(totalSamples) { i ->
        val t = i.toDouble() / sampleRate
        val rawWave = 0.60 * sin(twoPi * frequencyHz * t) +
            0.28 * sin(twoPi * 2.0 * frequencyHz * t) +
            0.12 * sin(twoPi * 3.0 * frequencyHz * t)

        val fadeIn = if (i < fadeInSamples) i.toDouble() / fadeInSamples else 1.0
        val remaining = totalSamples - 1 - i
        val fadeOut = if (remaining < fadeOutSamples) remaining.toDouble() / fadeOutSamples else 1.0
        val decay = exp(-2.2 * t)

        val sample = (rawWave * fadeIn * fadeOut * decay * maxAmplitude).roundToInt()
        sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}

class ReferenceTonePlayer(
    private val sampleRate: Int = 44100,
    private val durationSec: Double = 2.5
) {
    private var activeTrack: AudioTrack? = null

    fun play(frequencyHz: Double) {
        stop()
        val pcm = generatePluckedPcm(
            frequencyHz = frequencyHz,
            durationSec = durationSec,
            sampleRate = sampleRate
        )
        if (pcm.isEmpty()) return

        val bufferSizeBytes = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSizeBytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(pcm, 0, pcm.size)
        track.play()
        activeTrack = track
    }

    fun stop() {
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}
