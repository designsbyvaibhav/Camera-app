package com.designsbyvaibhav.camera

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.Executors

// Where the voices live: next to the photos, in the app's own storage, under the name of their photo.
// Like photos, a finished voice is never deleted or replaced.
class Voices(root: File) {
    private val dir = File(root, "voices").apply { mkdirs() }
    fun file(id: String) = File(dir, "$id.m4a")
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
    fun level() = try { kotlin.math.sqrt((tape?.maxAmplitude ?: 0) / 32767f) } catch (e: RuntimeException) { 0f }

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

// Plays a voice until it ends, is cancelled, or something else (a call, say) needs the sound. at: how far it is, 0 to 1
suspend fun play(c: Context, file: File, at: (Float) -> Unit) {
    val audio = c.getSystemService(AudioManager::class.java); var on = true
    val focus = quietOthers(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, AudioAttributes.USAGE_MEDIA) { on = false }
    val m = MediaPlayer()
    try {
        m.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        withContext(Dispatchers.IO) { m.setDataSource(file.path); m.prepare() }
        audio.requestAudioFocus(focus); m.start()
        while (on && m.isPlaying) { at(m.currentPosition / m.duration.coerceAtLeast(1).toFloat()); delay(40) }
    } finally { m.release(); audio.abandonAudioFocusRequest(focus) }
}
