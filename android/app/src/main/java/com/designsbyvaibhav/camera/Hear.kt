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

// What a voice says, written down by the phone itself: the recording is never sent anywhere. Null when the phone can't do it;
// if that is because it has no English yet, it gets it, and a later try works.
private const val RATE = 16_000

class Said(val words: String, val whole: Boolean) // whole: as far as the phone can tell, nothing is missing
private fun count(words: String) = words.split(' ').size
// Of an earlier try and a new one, the one that says most. A good new try settles it.
fun better(had: Said?, new: Said?) = if (had == null || new == null) had ?: new else Said(if (count(new.words) >= count(had.words)) new.words else had.words, had.whole || new.whole)

suspend fun hear(c: Context, voice: File): Said? {
    if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) return null
    val sound = File.createTempFile("voice", ".pcm", c.cacheDir)
    try {
        val all = withContext(Dispatchers.IO) { speech(voice) }
        return withContext(Dispatchers.Main) { listen(c, all, sound) }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.e("Hear", "can't write it down", e); return null } finally { sound.delete() }
}

// The way speech recognition likes it: 16,000 samples a second, and not too quiet
private fun speech(voice: File): ShortArray {
    var all = ShortArray(0); var n = 0; var rate = 44_100; var channels = 1
    val long = decode(voice) { pcm, _, f ->
        rate = f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
        val more = pcm.remaining(); if (n + more > all.size) all = all.copyOf((n + more) * 2); pcm.get(all, n, more); n += more
    }
    check(n / channels * 1_000_000L / rate > long * .9) { "only a part could be unpacked" }
    return slower(all.copyOf(n), channels, rate)
}
// and with a moment of silence at the end
private fun pcm(part: ShortArray): ByteArray { val b = ByteBuffer.allocate((part.size + RATE / 2) * 2).order(ByteOrder.LITTLE_ENDIAN); b.asShortBuffer().put(part); return b.array() }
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

// Cuts speech in the middle of its pauses. Parts without any speech are left out.
fun sentences(all: ShortArray, rate: Int = RATE): List<ShortArray> {
    val step = rate / 50; val n = all.size / step; if (n == 0) return listOf(all)
    val loud = FloatArray(n) { i -> var sum = 0.0; for (k in i * step until (i + 1) * step) sum += all[k].toDouble() * all[k]; kotlin.math.sqrt(sum / step).toFloat() }
    val sorted = loud.sorted(); val least = sorted[n / 20]; val most = sorted[n * 19 / 20]; val speech = least + (most - least) * .12f
    val cuts = arrayListOf(0); var last = -1 // the last moment with speech
    for (i in 0 until n) if (loud[i] > speech) { if (last >= 0 && i - last > HEAR_PAUSE / 20) cuts.add((last + i) / 2 * step); last = i }
    cuts.add(all.size)
    return cuts.zipWithNext { a, b -> all.copyOfRange(a, b) }
}

// The English to listen for: the phone's own kind if it is there, or else any that is
fun english(have: List<String>, own: Locale = Locale.getDefault()): String? {
    val all = have.map { it.replace('_', '-') }.filter { it.lowercase().startsWith("en") }
    return all.find { it.equals(own.toLanguageTag(), true) } ?: all.find { it.endsWith("-" + own.country, true) } ?: all.find { it.equals("en-US", true) } ?: all.firstOrNull()
}

// how listening ended, next to the errors a phone can give
private const val WHOLE = 0; private const val ONCE = -1; private const val LATE = -2

// sound: a file to hand it over in
@RequiresApi(33)
internal suspend fun listen(c: Context, all: ShortArray, sound: File): Said? {
    val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
    fun ask(tongue: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tongue).putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
    try {
        val can = withTimeoutOrNull(5000) { support(c, r, ask("en-US")) }
        var tongue = "en-US"
        if (can != null) {
            val ready = english(can.installedOnDeviceLanguages)
            if (ready == null) {
                val soon = english(can.pendingOnDeviceLanguages); val possible = english(can.supportedOnDeviceLanguages) ?: return null
                if (soon == null) r.triggerModelDownload(ask(possible))
                return null
            }
            tongue = ready
        }
        // adds what is heard to parts, and gives how it ended
        suspend fun write(part: ShortArray, pauses: Boolean, parts: MutableList<String>): Int {
            withContext(Dispatchers.IO) { sound.writeBytes(pcm(part)) }
            return ParcelFileDescriptor.open(sound, ParcelFileDescriptor.MODE_READ_ONLY).use { from ->
                val i = ask(tongue).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, from).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                if (pauses) i.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                (withTimeoutOrNull(HEAR_LEAST + HEAR_TIMES * part.size * 1000L / RATE) { answer(r, i, parts) } ?: LATE).also { if (it != WHOLE && it != ONCE) r.cancel() }
            }
        }
        // First in one go, pauses and all.
        val parts = ArrayList<String>(); val end = write(all, true, parts); val first = tidy(parts)
        if (end == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) { r.triggerModelDownload(ask(tongue)); return first?.let { Said(it, false) } }
        val sentences = sentences(all)
        if (first != null && (end == WHOLE || end == ONCE && sentences.size == 1)) return Said(first, true)
        // Some phones stop at the first pause, or halfway. Then they get the speech sentence by sentence, so there is no pause to stop at.
        val each = ArrayList<String>(); var whole = true
        for (x in sentences) {
            var e = write(x, false, each); if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) { delay(500); e = write(x, false, each) }
            if (e != WHOLE && e != ONCE && e != SpeechRecognizer.ERROR_NO_MATCH && e != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) whole = false // the last two: there were no words in it
        }
        return better(first?.let { Said(it, false) }, tidy(each)?.let { Said(it, whole) })
    } finally { r.destroy() }
}

@RequiresApi(33)
private suspend fun support(c: Context, r: SpeechRecognizer, i: Intent) = suspendCancellableCoroutine<RecognitionSupport?> { back ->
    r.checkRecognitionSupport(i, c.mainExecutor, object : RecognitionSupportCallback {
        override fun onSupportResult(can: RecognitionSupport) { if (back.isActive) back.resumeWith(Result.success(can)) }
        override fun onError(error: Int) { if (back.isActive) back.resumeWith(Result.success(null)) }
    })
}

// adds everything that is heard to parts, and gives how it ended
private suspend fun answer(r: SpeechRecognizer, i: Intent, parts: MutableList<String>) = suspendCancellableCoroutine<Int> { back ->
    val from = parts.size
    fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull { it.isNotBlank() }
    fun end(how: Int) { if (back.isActive) back.resumeWith(Result.success(how)) }
    r.setRecognitionListener(object : RecognitionListener {
        override fun onSegmentResults(b: Bundle) { if (back.isActive) best(b)?.let(parts::add) }
        override fun onEndOfSegmentedSession() = end(WHOLE)
        override fun onResults(b: Bundle?) {
            val last = best(b); val mine = parts.subList(from, parts.size)
            // usually the next part; but it can also be the last one again, or all of them together
            if (back.isActive && last != null && last != mine.lastOrNull()) { if (mine.isNotEmpty() && last.startsWith(mine.joinToString(" "), true)) mine.clear(); parts.add(last) }
            end(ONCE)
        }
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
// No more than fits on a poster, and never half a word
fun fit(words: String, most: Int = WORDS_MOST) = if (words.length <= most) words else words.take(most).substringBeforeLast(' ').trimEnd(',', '.', ' ') + "…"
