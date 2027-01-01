package com.designsbyvaibhav.camera

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.speech.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*
import java.io.File
import java.util.concurrent.Executor
import kotlin.math.sin

// a stand-in for the phone's speech recognition: what it does with each question, and whether it is asked to go on after a pause
private lateinit var phone: (RecognitionListener, Boolean) -> Unit
@Implements(SpeechRecognizer::class)
class FakeRecognizer {
    private lateinit var l: RecognitionListener
    @Implementation fun setRecognitionListener(x: RecognitionListener) { l = x }
    @Implementation fun startListening(i: Intent) = phone(l, i.hasExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION))
    @Implementation fun cancel() {}
    @Implementation fun destroy() {}
    @Implementation fun triggerModelDownload(i: Intent) {}
    @Implementation fun checkRecognitionSupport(i: Intent, e: Executor, c: RecognitionSupportCallback) = c.onError(1)
    companion object { @JvmStatic @Implementation fun createOnDeviceSpeechRecognizer(c: Context): SpeechRecognizer = SpeechRecognizer.createSpeechRecognizer(c) }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [33], shadows = [FakeRecognizer::class])
class HearTest {
    private val a = "We drove out to the lighthouse and it was closed."; private val b = "But this old man let us in."; private val c = "I want to remember how the air tasted."
    private val all = "$a $b $c"
    private fun of(t: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(t)) }
    // three times a second and a half of sound, with pauses of 0.8 seconds and a little noise
    private val voice = ShortArray(16_000 * 61 / 10) { val t = it / 16_000.0; val on = t % 2.3 < 1.5; ((if (on) 9000 else 90) * sin(t * 1400)).toInt().toShort() }
    private fun hears(does: (RecognitionListener, Boolean) -> Unit) = runBlocking { phone = does; listen(RuntimeEnvironment.getApplication(), voice, File.createTempFile("sound", ".pcm")) }
    private fun whole(x: Said?) { assertEquals(all, x?.words); assertTrue(x!!.whole) }
    private fun bySentence(first: (RecognitionListener) -> Unit): Said? { val left = ArrayDeque(listOf(a, b, c)); return hears { l, pauses -> if (pauses) first(l) else l.onResults(of(left.removeFirst())) } }

    @Test fun `speech is cut at its pauses, and nothing of it gets lost`() {
        val s = sentences(voice); assertEquals(3, s.size); assertEquals(voice.toList(), s.flatMap { it.toList() })
        assertEquals(1, sentences(ShortArray(40)).size); assertEquals(1, sentences(ShortArray(16_000)).size)
    }
    @Test fun `a phone that hears all of it is asked once`() { var asked = 0; whole(hears { l, _ -> asked++; listOf(a, b, c).forEach { l.onSegmentResults(of(it)) }; l.onEndOfSegmentedSession() }); assertEquals(1, asked) }
    @Test fun `a phone that stops at the first pause still hears all of it`() = whole(bySentence { it.onResults(of(a)) })
    @Test fun `a phone that gives up halfway still hears all of it`() = whole(bySentence { it.onSegmentResults(of(a)); it.onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) })
    @Test fun `a phone that can't go on after a pause still hears all of it`() = whole(bySentence { it.onError(SpeechRecognizer.ERROR_CLIENT) })
    @Test fun `the last sentence counts, in whatever way it comes`() {
        for (last in listOf(c, all)) { val x = hears { l, pauses -> if (pauses) { l.onSegmentResults(of(a)); l.onSegmentResults(of(b)); l.onResults(of(last)) } else l.onError(SpeechRecognizer.ERROR_NO_MATCH) }; assertEquals(all, x?.words) }
    }
    @Test fun `when it keeps failing, what was heard is kept but not taken for all of it`() {
        val x = hears { l, pauses -> if (pauses) l.onSegmentResults(of(a)); l.onError(SpeechRecognizer.ERROR_CLIENT) }; assertEquals(a, x?.words); assertFalse(x!!.whole)
        assertNull(hears { l, _ -> l.onError(SpeechRecognizer.ERROR_CLIENT) })
    }

    @Test fun `words that may not be whole get another try, whole ones don't`() = runBlocking {
        val dir = java.nio.file.Files.createTempDirectory("v").toFile(); val v = Voices(dir); File(dir, "voices/a.txt").writeText(a) // as version 1.16 left it
        var tries = 0; fun app(hear: Said?) = State(Store(dir)).apply { remembered = { v.words(it) }; this.hear = { assertEquals(a, words["a"]); tries++; hear }; write = { id, w -> v.write(id, w) } }
        app(null).run { listen("a"); assertEquals(a, words["a"]) }
        app(Said(a.take(20), false)).run { listen("a"); assertEquals("never fewer words than before", a, words["a"]) }
        app(Said(all, true)).run { listen("a"); listen("a"); assertEquals(all, words["a"]) }; assertEquals(3, tries)
        app(null).run { listen("a"); assertEquals(all, words["a"]) }; assertEquals(3, tries)
    }

    @Test fun `long words end at a word`() {
        assertEquals("One two", fit("One two", 7)); assertEquals("One two…", fit("One two, three", 10)); assertTrue(fit("word ".repeat(900)).length <= WORDS_MOST + 1)
    }

    @Test fun `words never touch the photo or the edge of the poster`() {
        val face = RuntimeEnvironment.getApplication().resources.getFont(R.font.handwriting); val src = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val long = List(14) { all }.joinToString(" "); val px = IntArray(620 * 877)
        for (n in (20..500 step 6) + listOf(700, 1000, 1200, WORDS_MOST)) {
            val words = long.take(n); assertTrue("$n", wordsTall(words, face) <= 1f)
            poster(src, "", "", words, face, 620).run { getPixels(px, 0, 620, 0, 0, 620, 877); recycle() }
            for (y in 0 until 555) for (x in 0 until 620) { val p = px[y * 620 + x]; if (Color.blue(p) - Color.red(p) > 50) assertTrue("$n letters: ink at $x, $y", x in 12..307) }
        }
    }
}
