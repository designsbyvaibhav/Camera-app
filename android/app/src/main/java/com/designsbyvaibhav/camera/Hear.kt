package com.designsbyvaibhav.camera

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.*
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

// What a voice says, written down by the phone itself: the recording is never sent anywhere.
// words: null when the phone couldn't do it. coming: it is still getting its English ready, later it can.
class Heard(val words: String?, val coming: Boolean = false)
private const val RATE = 16_000

suspend fun hear(c: Context, voice: File): Heard {
    if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) return Heard(null)
    val sound = File.createTempFile("voice", ".pcm", c.cacheDir)
    try {
        withContext(Dispatchers.IO) { sound.writeBytes(speech(voice)) }
        return withContext(Dispatchers.Main) { listen(c, sound) }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.e("Hear", "can't write it down", e); return Heard(null) } finally { sound.delete() }
}

// The way speech recognition likes it: 16,000 samples a second, not too quiet, and a moment of silence at the end
private fun speech(voice: File): ByteArray {
    var all = ShortArray(0); var n = 0; var rate = 44_100; var channels = 1
    decode(voice) { pcm, _, f ->
        rate = f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
        val more = pcm.remaining(); if (n + more > all.size) all = all.copyOf((n + more) * 2); pcm.get(all, n, more); n += more
    }
    val out = slower(all.copyOf(n), channels, rate); val b = ByteBuffer.allocate((out.size + RATE / 2) * 2).order(ByteOrder.LITTLE_ENDIAN); b.asShortBuffer().put(out); return b.array()
}
fun slower(all: ShortArray, channels: Int, rate: Int): ShortArray {
    val step = rate.toDouble() / RATE; val frames = all.size / channels; val out = FloatArray((frames / step).toInt()); var most = 1f
    for (i in out.indices) {
        val a = (i * step).toInt(); val z = min(frames, maxOf(a + 1, ((i + 1) * step).toInt())); var sum = 0f
        for (k in a * channels until z * channels) sum += all[k]
        out[i] = sum / ((z - a) * channels); most = maxOf(most, abs(out[i]))
    }
    val louder = min(8f, 29_000 / most).coerceAtLeast(1f)
    return ShortArray(out.size) { (out[it] * louder).toInt().coerceIn(-32768, 32767).toShort() }
}

// The English to listen for: the phone's own kind if it is there, or else any that is
fun english(have: List<String>, own: Locale = Locale.getDefault()): String? {
    val all = have.map { it.replace('_', '-') }.filter { it.lowercase().startsWith("en") }
    return all.find { it.equals(own.toLanguageTag(), true) } ?: all.find { it.endsWith("-" + own.country, true) } ?: all.find { it.equals("en-US", true) } ?: all.firstOrNull()
}

@RequiresApi(33)
private suspend fun listen(c: Context, sound: File): Heard {
    val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
    fun ask(tongue: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tongue).putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
    try {
        val can = withTimeoutOrNull(5000) { support(c, r, ask("en-US")) }
        var tongue = "en-US"
        if (can != null) {
            val ready = english(can.installedOnDeviceLanguages)
            if (ready == null) {
                val soon = english(can.pendingOnDeviceLanguages); val possible = english(can.supportedOnDeviceLanguages) ?: return Heard(null, soon != null)
                if (soon == null) r.triggerModelDownload(ask(possible))
                return Heard(null, true)
            }
            tongue = ready
        }
        // in one go, pauses and all; a phone that doesn't know how gets a second, simpler question
        for (whole in listOf(true, false)) ParcelFileDescriptor.open(sound, ParcelFileDescriptor.MODE_READ_ONLY).use { from ->
            val i = ask(tongue).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, from).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            if (whole) i.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
            val (parts, error) = withTimeoutOrNull(20_000) { answer(r, i) } ?: (emptyList<String>() to SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            tidy(parts)?.let { return Heard(it) }
            if (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) { r.triggerModelDownload(ask(tongue)); return Heard(null, true) }
            r.cancel()
        }
        return Heard(null)
    } finally { r.destroy() }
}

@RequiresApi(33)
private suspend fun support(c: Context, r: SpeechRecognizer, i: Intent) = suspendCancellableCoroutine<RecognitionSupport?> { back ->
    r.checkRecognitionSupport(i, c.mainExecutor, object : RecognitionSupportCallback {
        override fun onSupportResult(can: RecognitionSupport) { if (back.isActive) back.resumeWith(Result.success(can)) }
        override fun onError(error: Int) { if (back.isActive) back.resumeWith(Result.success(null)) }
    })
}

// everything that was heard, and the error if there was one
private suspend fun answer(r: SpeechRecognizer, i: Intent) = suspendCancellableCoroutine<Pair<List<String>, Int>> { back ->
    val parts = ArrayList<String>()
    fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull { it.isNotBlank() }
    fun end(error: Int = 0) { if (back.isActive) back.resumeWith(Result.success(parts.toList() to error)) }
    r.setRecognitionListener(object : RecognitionListener {
        override fun onSegmentResults(b: Bundle) { best(b)?.let(parts::add) }
        override fun onEndOfSegmentedSession() = end()
        override fun onResults(b: Bundle?) { if (parts.isEmpty()) best(b)?.let(parts::add); end() }
        override fun onError(error: Int) = end(error)
        override fun onReadyForSpeech(b: Bundle?) {}; override fun onBeginningOfSpeech() {}; override fun onRmsChanged(v: Float) {}; override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}; override fun onPartialResults(b: Bundle?) {}; override fun onEvent(t: Int, b: Bundle?) {}
    })
    r.startListening(i)
}

fun tidy(parts: List<String>): String? {
    val t = parts.joinToString(" ") { it.trim() }.replace(Regex("\\s+"), " ").trim().ifEmpty { return null }
    return t.replaceFirstChar { it.uppercase() } + if (t.last().isLetterOrDigit()) "." else ""
}
