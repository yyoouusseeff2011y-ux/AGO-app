package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.SoundEffectConstants
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

object SoundEffects {
    @Volatile
    var enabled: Boolean = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun playClick(view: View? = null) {
        if (!enabled) return
        if (view != null) {
            view.playSoundEffect(SoundEffectConstants.CLICK)
        } else {
            playTone(freqHz = 950.0, durationMs = 24, volume = 0.14)
        }
    }

    fun playLikePop(context: Context? = null) {
        if (enabled) {
            playChime(580.0, 880.0, 55, 0.22)
        }
        context?.let { vibrateLight(it) }
    }

    fun playComment() = if (enabled) playTone(760.0, 35, 0.16) else Unit
    fun playSend() = if (enabled) playChime(620.0, 960.0, 45, 0.18) else Unit
    fun playFollow() = if (enabled) playChime(520.0, 780.0, 60, 0.18) else Unit
    fun playCameraShutter() = if (enabled) playTone(1250.0, 30, 0.20) else Unit
    fun playShare() = if (enabled) playTone(820.0, 38, 0.16) else Unit
    fun playOpenChat() = if (enabled) playTone(680.0, 32, 0.15) else Unit

    fun vibrateLight(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(28, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(28, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(28)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun playTone(freqHz: Double, durationMs: Int, volume: Double) {
        scope.launch {
            runCatching {
                val sampleRate = 22050
                val count = (sampleRate * durationMs / 1000.0).toInt().coerceAtLeast(1)
                val samples = ShortArray(count)
                for (i in 0 until count) {
                    val env = 1.0 - (i.toDouble() / count)
                    samples[i] = (sin(2.0 * PI * i * freqHz / sampleRate) * Short.MAX_VALUE * volume * env).toInt().toShort()
                }
                playPcm(samples, sampleRate)
            }
        }
    }

    private fun playChime(startHz: Double, endHz: Double, durationMs: Int, volume: Double) {
        scope.launch {
            runCatching {
                val sampleRate = 22050
                val count = (sampleRate * durationMs / 1000.0).toInt().coerceAtLeast(1)
                val samples = ShortArray(count)
                var phase = 0.0
                for (i in 0 until count) {
                    val t = i.toDouble() / count
                    val freq = startHz + (endHz - startHz) * t
                    phase += 2.0 * PI * freq / sampleRate
                    val env = 1.0 - t * 0.65
                    samples[i] = (sin(phase) * Short.MAX_VALUE * volume * env).toInt().toShort()
                }
                playPcm(samples, sampleRate)
            }
        }
    }

    private fun playPcm(samples: ShortArray, sampleRate: Int) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(samples.size * 2)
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
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(samples, 0, samples.size)
        track.play()
        Thread.sleep((samples.size * 1000L / sampleRate) + 40L)
        track.release()
    }
}
