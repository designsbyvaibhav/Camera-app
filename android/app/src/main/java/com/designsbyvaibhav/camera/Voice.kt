package com.designsbyvaibhav.camera

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.*
import java.io.File
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.sqrt

// Where the voices live: next to the photos, in the app's own storage, under the name of their photo.
// Like photos, a finished voice is never deleted or replaced.
class Voices(root: File) {
    private val dir = File(root, "voices").apply { mkdirs() }
    fun file(id: String) = File(dir, "$id.m4a")
    // What was said, once the phone has written it down: in .said if that is all of it, in .txt if something may be missing.
    // Up to version 1.16 it was always in .txt, also when it stopped halfway.
    private fun read(name: String) = File(dir, name).takeIf { it.exists() }?.readText()?.ifBlank { null }
    fun words(id: String) = read("$id.said")?.let { Said(it, true) } ?: read("$id.txt")?.let { Said(it, false) }
    fun write(id: String, said: Said) { val new = File(dir, "$id.words"); new.writeText(said.words); check(new.renameTo(File(dir, if (said.whole) "$id.said" else "$id.txt"))) }
    fun part(id: String) = File(dir, "$id.part") // still being recorded
    fun all(): List<String> = (dir.list() ?: emptyArray()).filter { it.endsWith(".m4a") }.map { it.removeSuffix(".m4a") }
}

private fun quietOthers(kind: Int, usage: Int, lost: () -> Unit = {}) = AudioFocusRequest.Builder(kind)
    .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
    .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) lost() }.build()

private val booth = Executors.newSingleThreadExecutor()

// Records one voice at a time. Starting and stopping can take a moment, so both happen off the screen's thread, in order.
class Recorder(private val c: Context, private val voices: Voices) {
    @Volatile private var tape: MediaRecorder? = null; private var id = ""; private var from = 0L
    private val audio = c.getSystemService(AudioManager::class.java)
    private val focus = quietOthers(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE, AudioAttributes.USAGE_MEDIA)

    // started: true when it is listening, false when the microphone can't be used
    fun start(photo: String, started: (Boolean) -> Unit) = booth.execute {
        if (tape != null || voices.file(photo).exists()) return@execute
        SystemClock.sleep(VOICE_AFTER) // the shutter's click isn't part of the memory
        @Suppress("DEPRECATION") val m = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(c) else MediaRecorder()
        try {
            audio.requestAudioFocus(focus)
            m.setAudioSource(MediaRecorder.AudioSource.MIC); m.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            m.setAudioChannels(1); m.setAudioSamplingRate(44100); m.setAudioEncodingBitRate(96_000); m.setOutputFile(voices.part(photo))
            m.prepare(); m.start()
            tape = m; id = photo; from = SystemClock.elapsedRealtime(); started(true)
        } catch (e: Exception) {
            Log.e("Voice", "can't record", e); m.release(); audio.abandonAudioFocusRequest(focus); voices.part(photo).delete(); started(false)
        }
    }

    // How loud it was since the last time this was asked, 0 to 1. Quiet speech should still show, hence the root.
    fun level() = try { sqrt((tape?.maxAmplitude ?: 0) / 32767f) } catch (e: RuntimeException) { 0f }

    // Safe to call at any time. ended gets the photo's id, and whether it has a voice now.
    fun stop(ended: (String, Boolean) -> Unit) = booth.execute {
        val m = tape ?: return@execute; tape = null
        val whole = try { m.stop(); true } catch (e: RuntimeException) { false } // it stopped before there was any sound
        m.release(); audio.abandonAudioFocusRequest(focus)
        val part = voices.part(id)
        val kept = whole && SystemClock.elapsedRealtime() - from >= VOICE_LEAST && part.renameTo(voices.file(id))
        if (!kept) part.delete()
        ended(id, kept)
    }
}

// Plays a voice until it ends, is cancelled, or something else (a call, say) needs the sound.
// from: where to start; at: how far it is. Both 0 to 1
suspend fun play(c: Context, file: File, from: Float, at: (Float) -> Unit) {
    val audio = c.getSystemService(AudioManager::class.java); var on = true
    val focus = quietOthers(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, AudioAttributes.USAGE_MEDIA) { on = false }
    val m = MediaPlayer()
    try {
        m.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        withContext(Dispatchers.IO) { m.setDataSource(file.path); m.prepare() }
        if (from > 0) m.seekTo((from * m.duration).toInt()); audio.requestAudioFocus(focus); m.start()
        while (on && m.isPlaying) { at(m.currentPosition / m.duration.coerceAtLeast(1).toFloat()); delay(40) }
    } finally { m.release(); audio.abandonAudioFocusRequest(focus) }
}

// A voice as it is drawn on its Polaroid: how loud each part of it is, 0 to 1, and how long it takes
class Wave(val levels: List<Float>, val seconds: Int)
const val WAVES = 22

// Unpacks a voice, piece by piece: the sound, when it is (in millionths of a second), and what kind of sound it is. Gives how long it takes.
fun decode(file: File, each: (ShortBuffer, Long, MediaFormat) -> Unit): Long {
    val from = MediaExtractor(); var codec: MediaCodec? = null
    try {
        from.setDataSource(file.path); val f = from.getTrackFormat(0); from.selectTrack(0); val info = MediaCodec.BufferInfo(); var fed = false
        val m = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!); codec = m; m.configure(f, null, null, 0); m.start()
        val until = SystemClock.elapsedRealtime() + 8000
        while (SystemClock.elapsedRealtime() < until) {
            if (!fed) m.dequeueInputBuffer(5000).takeIf { it >= 0 }?.let { i ->
                val n = from.readSampleData(m.getInputBuffer(i)!!, 0)
                if (n < 0) { fed = true; m.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM) } else { m.queueInputBuffer(i, 0, n, from.sampleTime, 0); from.advance() }
            }
            val o = m.dequeueOutputBuffer(info, 5000); if (o < 0) continue
            if (info.size > 0) each(m.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder()).asShortBuffer(), info.presentationTimeUs, m.outputFormat)
            m.releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        return f.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1)
    } finally { try { codec?.release() } catch (e: Exception) {}; from.release() }
}

fun waveOf(file: File): Wave? = try {
    val pieces = ArrayList<Triple<Long, Double, Int>>()
    val long = decode(file) { pcm, at, _ -> var sum = 0.0; val n = pcm.remaining(); while (pcm.hasRemaining()) { val v = pcm.get() / 32768.0; sum += v * v }; pieces.add(Triple(at, sum, n)) }
    val sum = DoubleArray(WAVES); val count = IntArray(WAVES)
    for ((t, v, n) in pieces) { val at = (t * WAVES / long).toInt().coerceIn(0, WAVES - 1); sum[at] += v; count[at] += n }
    val loud = List(WAVES) { sqrt(sqrt(sum[it] / max(1, count[it]))).toFloat() }; val most = loud.max(); val least = loud.min()
    Wave(loud.map { if (most - least > .02f) (it - least) / (most - least) else 0f }, ((long + 500_000) / 1_000_000).toInt())
} catch (e: Exception) { Log.e("Voice", "can't draw", e); null }
