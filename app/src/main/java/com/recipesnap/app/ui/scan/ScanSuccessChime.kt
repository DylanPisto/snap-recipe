package com.recipesnap.app.ui.scan

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object ScanSuccessChime {
    private const val SAMPLE_RATE = 44100
    private const val DURATION_SEC = 0.48

    suspend fun playDing(context: Context): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null && audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
                return@runCatching
            }

            val totalSamples = (SAMPLE_RATE * DURATION_SEC).toInt()
            val pcm = ShortArray(totalSamples)
            val f1 = 659.25
            val f2 = 987.77
            val f3 = 1318.51
            val secondNoteStart = 0.065

            for (i in 0 until totalSamples) {
                val t = i.toDouble() / SAMPLE_RATE.toDouble()
                val env1 = exp(-t * 10.5) * (t / 0.006).coerceAtMost(1.0)
                val note1 = (
                    sin(2.0 * PI * f1 * t) * 0.42 +
                        sin(2.0 * PI * f1 * 2.0 * t) * 0.08
                    ) * env1
                val note2 = if (t >= secondNoteStart) {
                    val t2 = t - secondNoteStart
                    val env2 = exp(-t2 * 7.8) * (t2 / 0.005).coerceAtMost(1.0)
                    (
                        sin(2.0 * PI * f2 * t2) * 0.52 +
                            sin(2.0 * PI * f3 * t2) * 0.22
                        ) * env2
                } else {
                    0.0
                }
                val sample = (note1 + note2).coerceIn(-0.95, 0.95) * 0.55
                pcm[i] = (sample * Short.MAX_VALUE).toInt().toShort()
            }

            val bufferBytes = totalSamples * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            try {
                track.write(pcm, 0, totalSamples)
                track.play()
                delay(520L)
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }
}
