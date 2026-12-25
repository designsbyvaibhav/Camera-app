package com.designsbyvaibhav.camera

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

// The click and the small vibrations.
class Feel(context: Context) {
    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val click: AudioTrack? = try { make() } catch (e: Exception) { null }

    fun buzz(ms: Long) { try { vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (e: Exception) {} }
    fun click() { try { click?.run { if (playState == AudioTrack.PLAYSTATE_PLAYING) stop(); reloadStaticData(); play() } } catch (e: Exception) {} }

    // two short bursts of filtered noise, like a shutter opening and closing
    private fun make(): AudioTrack {
        val rate = 44100; val a = FloatArray(rate / 8); val r = Random(7)
        for ((at, loud, pitch) in listOf(Triple(0f, .22f, 2600f), Triple(.07f, .14f, 1700f))) {
            val w = 2 * PI * pitch / rate; val q = sin(w) / (2 * .8)
            val b0 = q / (1 + q); val a1 = -2 * cos(w) / (1 + q); val a2 = (1 - q) / (1 + q)
            var x1 = .0; var x2 = .0; var y1 = .0; var y2 = .0; val n = (rate * .03).toInt(); val from = (at * rate).toInt()
            for (i in 0 until n + 600) {
                val x = if (i < n) (r.nextDouble() * 2 - 1) * (1 - i.toDouble() / n).pow(6) else .0
                val y = b0 * (x - x2) - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y
                if (from + i < a.size) a[from + i] += (y * loud * 2).toFloat()
            }
        }
        val pcm = ShortArray(a.size) { (a[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build().apply { write(pcm, 0, pcm.size) }
    }
}
