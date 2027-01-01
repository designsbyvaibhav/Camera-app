package com.designsbyvaibhav.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.geometry.Offset
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.sin

// Draws the real screens. With -Dshots=<folder> the pictures are kept there to look at.
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots")?.let(::File)
    private lateinit var view: android.view.View
    private fun show(s: State, zoom: (Float) -> Unit = {}, shoot: (Boolean) -> Boolean = { true }, keep: (Shot) -> Unit = {}, endVoice: () -> Unit = {}, play: suspend (Shot, Float, (Float) -> Unit) -> Unit = { _, _, _ -> }) =
        rule.setContent { view = androidx.compose.ui.platform.LocalView.current; App(s, null, null, zoom, { _, voice -> shoot(voice) }, { keep(it) }, endVoice, play) }
    private fun change(f: () -> Unit) { rule.runOnUiThread { f(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() } }
    private fun snap(name: String) { val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }; if (dir != null) File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    // The simulated phone sets up its picture reading on first use, and crashes when several photos do that at once.
    @org.junit.Before fun readOnePicture() {
        val f = File.createTempFile("one", ".png"); f.outputStream().use { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertNotNull(BitmapFactory.decodeFile(f.path)); f.delete()
    }

    private fun state(vararg ages: Long): State {
        val s = State(Store(Files.createTempDirectory("s").toFile())); val now = System.currentTimeMillis(); clock = { now }
        val src = dir?.let { File(it, "in.png") }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        ages.forEachIndexed { i, a ->
            val shot = newShot(now - a, 0, FILMS[i % FILMS.size].name); val px = IntArray(1080 * 1080) { Color.rgb(200, 150, 90) }
            src?.getPixels(px, 0, 1080, 0, 0, 1080, 1080); develop(px, 1080, FILMS[i % FILMS.size], 1); s.store.add(shot, px); s.shots.add(shot)
        }
        return s
    }
    private val day = 86_400_000L
    private fun pass(ms: Long) { rule.mainClock.advanceTimeBy(ms) }

    @Test fun camera() {
        val s = state(); var took = 0
        show(s, shoot = { took++; true })
        change { s.live = true }; rule.waitForIdle(); snap("camera")
        rule.onNodeWithContentDescription(SHUTTER).performClick(); assertEquals(1, took)
        rule.onNodeWithContentDescription("Open the gallery").performClick(); rule.waitForIdle(); assertTrue(s.gallery); snap("empty")
        rule.onNodeWithContentDescription("Back to camera").performClick(); rule.waitForIdle(); assertFalse(s.gallery)
    }

    @Test fun shutterAnimation() {
        val s = state(); var zoom = 1f
        show(s, zoom = { zoom = it })
        change { s.live = true }; rule.waitForIdle()
        rule.onNodeWithContentDescription("Zoom in").performTouchInput { down(center); up() }; rule.waitForIdle(); assertEquals(1.25f, zoom, .001f)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription(SHUTTER).performClick(); for (i in 1..4) { pass(130); snap("fly$i") }
    }

    @Test fun galleryBothViewsAndUpClose() {
        val s = state(65_000, 80_000, 3_600_000, 5 * day, 5 * day + 60_000); var kept: Shot? = null
        show(s, keep = { kept = it })
        rule.mainClock.autoAdvance = false; change { s.gallery = true }
        repeat(12) { pass(100); Thread.sleep(60) }; snap("timeline")
        rule.onAllNodes(hasContentDescription("Photo taken", substring = true)).onFirst().performClick()
        pass(180); snap("lifting"); repeat(10) { pass(100); Thread.sleep(60) }; snap("close")
        rule.onNodeWithContentDescription("Save to your phone").performClick(); pass(100); assertEquals(s.shots[2], kept)
        rule.onNodeWithContentDescription("Close").performClick(); repeat(8) { pass(100) }
        rule.onNodeWithContentDescription("Save to your phone").assertDoesNotExist()
        rule.onNodeWithContentDescription("Cards").performClick(); repeat(8) { pass(100); Thread.sleep(60) }; snap("cards")
        val card = rule.onAllNodes(hasContentDescription("Photo", substring = true)).onFirst(); assertTrue(card.fetchSemanticsNode().size.width > view.width * .85)
        card.performClick(); pass(120); snap("cards-lift"); repeat(8) { pass(100) }; rule.onNodeWithContentDescription("Save to your phone").assertExists(); snap("cards-up")
    }

    @Test fun developingLook() {
        val m = 60_000L; val s = state(12_000, 45_000, 78_000, 106_000, 12 * m, 40 * m, 60 * m, day, day + m, day + 2 * m, day + 3 * m, 5 * day, 5 * day + m, 5 * day + 2 * m)
        for (k in listOf(1, 5, 8, 12)) s.voices.add(s.shots[k].id); s.wave = { Wave(List(WAVES) { i -> abs(sin(i * .21f) * sin(i * .73f + 1)).coerceIn(.04f, 1f) }, 9) }
        fun settle(n: Int = 10) { repeat(n) { change {}; pass(100); Thread.sleep(60) } }
        show(s); rule.mainClock.autoAdvance = false; change { s.gallery = true }; settle(25); snap("dev-grid")
        rule.onAllNodes(hasContentDescription("developing", substring = true))[1].performClick(); settle(); snap("dev-up"); rule.onNodeWithContentDescription("Close").performClick(); settle()
        rule.onNodeWithContentDescription("Cards").performClick(); settle(14); snap("dev-cards")
        rule.onRoot().performTouchInput { swipe(Offset(centerX, 1200f), Offset(centerX, 500f), 900) }; settle(14); snap("dev-cards2")
    }

    @Test fun `the timeline is a grid of four, grouped by day`() {
        val m = 60_000L; val s = state(*LongArray(20) { when { it < 3 -> longArrayOf(70_000, 12 * m, 40 * m)[it]; it < 7 -> day + it * m; it < 14 -> 5 * day + it * m; it < 16 -> 6 * day + it * m; else -> 9 * day + it * m } })
        for (k in listOf(1, 4, 9, 13, 17)) s.voices.add(s.shots[k].id)
        show(s); rule.mainClock.autoAdvance = false; change { s.gallery = true }; repeat(25) { pass(100); Thread.sleep(60) }; snap("grid")
        rule.onNodeWithText("Today").assertExists(); val all = rule.onAllNodes(hasContentDescription("Photo", substring = true))
        fun at(i: Int) = all[i].fetchSemanticsNode().positionInRoot
        for (i in 4..6) assertTrue(at(i).x > at(i - 1).x + 100) // one day, one row
        for (i in 11..13) assertTrue(at(i).y > at(i - 4).y + 100) // the fifth starts a new row
        all[1].performClick(); pass(60); snap("grid-lift0"); pass(60); snap("grid-lift"); repeat(9) { pass(100); Thread.sleep(60) }; snap("grid-up")
        rule.onNodeWithContentDescription("Close").performClick(); repeat(8) { pass(100) }
        rule.onRoot().performTouchInput { swipe(Offset(centerX, 1100f), Offset(centerX, 300f), 900) }; repeat(20) { pass(100); Thread.sleep(40) }; snap("grid-down")
    }

    @Test fun `in Cards a voice plays on the Polaroid itself, one at a time`() {
        val s = state(40 * 60_000L, 3 * 3_600_000L, day, 5 * day, 6 * day); for (k in listOf(0, 1, 4)) s.voices.add(s.shots[k].id); val now = ArrayList<Shot>()
        s.wave = { Wave(List(WAVES) { i -> abs(sin(i * .21f) * sin(i * .73f + 1)).coerceIn(.04f, 1f) }, 23) }
        show(s, play = { x, _, at -> now.add(x); at(.4f); try { kotlinx.coroutines.awaitCancellation() } finally { now.remove(x) } })
        fun settle(n: Int = 4) { repeat(n) { change {}; pass(100); Thread.sleep(40) } }
        fun tap(x: Float, y: Float) { rule.onRoot().performTouchInput { val at = Offset(width * x, height * y); down(at); up() }; settle() }
        rule.mainClock.autoAdvance = false; change { s.gallery = true }; pass(300); rule.onNodeWithContentDescription("Cards").performClick(); settle(20); snap("cards-voice")
        // anywhere in the white under the time plays; it does not open the Polaroid
        for ((x, y) in listOf(.07f to .615f, .1f to .682f, .5f to .64f, .92f to .66f)) { tap(x, y); assertEquals(listOf(s.shots[0]), now); if (x == .1f) snap("cards-playing"); tap(x, y); assertTrue(now.isEmpty()) }
        rule.onNodeWithContentDescription("Save to your phone").assertDoesNotExist()
        tap(.1f, .64f); rule.onRoot().performTouchInput { swipe(Offset(centerX, 1100f), Offset(centerX, 700f), 900) }; settle(8); snap("cards-second"); assertEquals(listOf(s.shots[0]), now)
        rule.onNodeWithContentDescription("Play your voice").performClick(); settle(); assertEquals(listOf(s.shots[1]), now) // the first one stopped
        rule.onAllNodes(hasContentDescription("Photo taken", substring = true))[1].performTouchInput { down(Offset(centerX, 200f)); up() }; settle(10); snap("cards-voice-up")
        assertEquals(listOf(s.shots[1]), now); rule.onNodeWithContentDescription("Pause your voice").assertExists() // opening it plays on
        rule.onNodeWithContentDescription("Close").performClick(); settle(10); assertTrue(now.isEmpty())
        rule.onNodeWithContentDescription("Back to camera").assertExists(); rule.onAllNodesWithContentDescription("Play your voice").onLast().performClick(); settle(); assertEquals(1, now.size)
        change { s.gallery = false }; settle(); assertTrue(now.isEmpty()) // nothing plays on over the camera
    }

    @Test fun `a photo with a voice can be saved as a poster, with what was said`() {
        val s = state(9 * 60_000L, 3 * 3_600_000L); s.voices.add(s.shots[0].id); val kept = ArrayList<Shot>(); val posters = ArrayList<String>(); val written = ArrayList<String>()
        s.wave = { Wave(List(WAVES) { i -> abs(sin(i * .21f) * sin(i * .73f + 1)).coerceIn(.04f, 1f) }, 9) }
        val ear = kotlinx.coroutines.CompletableDeferred<Said?>(); s.hear = { ear.await() }; s.keepPoster = { _, w -> posters.add(w) }; s.write = { _, w -> written.add(w.words) }
        show(s, keep = { kept.add(it) }); fun settle(n: Int = 8) { repeat(n) { change {}; pass(100); Thread.sleep(60) } }
        fun tap(what: String) { rule.onNodeWithContentDescription(what).performClick(); settle() }
        rule.mainClock.autoAdvance = false; change { s.gallery = true }; settle(10)
        rule.onNode(hasContentDescription("with your voice", substring = true)).performClick(); settle(10)
        val said = "The lighthouse was closed, but we climbed the fence and had the whole sea to ourselves."; val offer = rule.onNodeWithContentDescription("Make an A4 poster")
        tap("Save to your phone"); offer.assertDoesNotExist(); assertEquals(1, kept.size); s.hush() // still listening: no word of a poster
        ear.complete(Said(said, true)); settle(); tap("Save to your phone"); settle(); snap("choice"); assertEquals(1, kept.size); tap("Save the Polaroid"); assertEquals(2, kept.size); offer.assertDoesNotExist()
        tap("Save to your phone"); tap("Make an A4 poster"); settle(); snap("poster-ready"); rule.onNode(hasSetTextAction()).assertDoesNotExist()
        rule.onNodeWithContentDescription("Your poster: $said").assertExists(); tap("Save the poster"); assertEquals(listOf(said), posters)
        rule.onAllNodesWithContentDescription("Close").onLast().performClick(); settle(); assertEquals(posters, written); rule.onNodeWithContentDescription("Save the poster").assertDoesNotExist(); assertEquals(2, kept.size)
        tap("Close"); rule.onAllNodes(hasContentDescription("Photo taken", substring = true)).onLast().performClick(); settle(10)
        tap("Save to your phone"); assertEquals(3, kept.size); rule.onNodeWithContentDescription("Make an A4 poster").assertDoesNotExist() // no voice, no poster
    }

    @Test fun `when the phone can't write it down, no poster is offered`() {
        val s = state(9 * 60_000L); s.voices.add(s.shots[0].id); s.hear = { null }; var kept = 0; show(s, keep = { kept++; s.say("Saved to your gallery.", glad = true) }); fun settle() { repeat(9) { change {}; pass(100); Thread.sleep(50) } }
        rule.mainClock.autoAdvance = false; change { s.gallery = true }; settle()
        for (k in listOf("with your voice", "Save to your phone")) { rule.onNode(hasContentDescription(k, substring = true)).performClick(); settle() }
        settle(); snap("no-words"); assertEquals(1, kept); rule.onNodeWithContentDescription("Make an A4 poster").assertDoesNotExist()
    }

    @Test fun `messages are written by hand, and leave by themselves`() {
        val s = state(9 * 60_000L); show(s); fun line(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().size
        rule.mainClock.autoAdvance = false; change { s.live = true }; pass(2000); change { s.say("Missed that one.\nTry again.") }; pass(2500); snap("note-camera"); assertEquals(1, line("Missed that one.\nTry again."))
        pass(3500); change {}; pass(500); assertNull(s.message); assertEquals(0, line("Missed that one.\nTry again."))
        change { s.say("Allow the microphone\nin your settings.") }; pass(2500); snap("note-long")
        change { s.hush(); s.gallery = true }; pass(1000); change { s.say("Saved to your gallery.", glad = true) }; pass(2000); snap("note-glad")
        change { s.still = true; s.say("Couldn’t save. Try again.") }; pass(50); snap("note-still") // at once, when the phone skips animations
        change { s.hush() }; pass(500); change { s.say("Please allow the camera.", true) }; pass(9000); assertEquals(0, line("Please allow the camera.")); assertNotNull(s.message)
        change { s.gallery = false }; pass(1500); assertEquals(1, line("Please allow the camera.")) // that one stays, on the camera
    }

    @Test fun `ink only appears, in the order of writing`() {
        val face = org.robolectric.RuntimeEnvironment.getApplication().resources.getFont(R.font.handwriting); val w = Written("Still developing…", face, Color.RED, 56f, 700, 1f)
        fun ink(ms: Float) = IntArray(w.w * w.h).also { w.page(ms).getPixels(it, 0, w.w, 0, 0, w.w, w.h) }.map { it ushr 24 }
        fun right(p: List<Int>) = p.indices.filter { p[it] > 128 }.maxOfOrNull { it % w.w } ?: 0
        var last = ink(0f); assertTrue(last.sum() < 2000)
        for (k in 1..10) { val next = ink(w.takes * k / 10); assertTrue(next.indices.all { next[it] >= last[it] }); assertTrue(next.sum() > last.sum()); last = next }
        assertTrue(right(ink(w.takes * .3f)) < right(last) * .7f); assertTrue(last.max() == 255); assertTrue(w.takes < 2000)
    }

    @Test fun developingCantBeSavedYet() {
        val s = state(30_000); var kept = false
        show(s, keep = { kept = true })
        rule.mainClock.autoAdvance = false; change { s.gallery = true }; pass(900)
        rule.onNodeWithContentDescription("Photo still developing").performClick(); pass(900)
        rule.onNodeWithContentDescription("Save to your phone").performClick(); change {}
        if (dir != null) for (k in 0..44) { snap("write%02d".format(k)); pass(40) } else pass(1800) // the writing, step by step
        assertFalse(kept); assertTrue(s.message!!.startsWith("Still developing")); snap("notyet")
    }

    @Test fun `a tap takes a photo, holding also records until it is let go`() {
        val s = state(); val took = ArrayList<Boolean>(); var ended = 0; var zoomed = false
        show(s, zoom = { zoomed = true }, shoot = { took.add(it); if (it) s.recording = true; true }, endVoice = { ended++; s.recording = false })
        change { s.live = true }; rule.waitForIdle(); rule.mainClock.autoAdvance = false; val key = rule.onNodeWithContentDescription(SHUTTER)
        key.performTouchInput { down(center) }; pass(100); key.performTouchInput { up() }; pass(1000)
        assertEquals(listOf(false), took); assertEquals(0, ended)
        key.performTouchInput { down(center) }; pass(300); assertEquals(1, took.size); for (i in 0..27) { pass(32); snap("open%02d".format(i)) }; assertEquals(VOICE_MOST, s.left); repeat(100) { pass(64); if (it > 80) snap("wave%03d".format(it)); change { s.hear(kotlin.math.abs(kotlin.math.sin(it * .13f) * kotlin.math.sin(it * .47f + 1))) } }; snap("recording"); assertEquals(VOICE_MOST - 7, s.left)
        for (k in listOf("Zoom in", "Open the gallery")) rule.onNodeWithContentDescription(k, substring = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        pass(300); assertFalse(zoomed); assertFalse(s.gallery) // the hidden keys do nothing
        assertEquals(listOf(false, true), took); assertEquals(0, ended)
        key.performTouchInput { up() }; rule.waitForIdle(); for (i in 0..31) { pass(32); snap("shut%02d".format(i)) }; assertEquals(1, ended); assertEquals(2, took.size)
        key.performTouchInput { down(center) }; pass(VOICE_MOST * 1000L - 500); assertTrue(s.recording); assertEquals(1, s.left); pass(2500); assertFalse(s.recording); key.performTouchInput { up() }; pass(100)
        assertEquals(3, took.size)
    }

    @Test fun `a voice can be heard up close, and stops when the Polaroid goes back`() {
        val s = state(3_600_000, 5 * day); s.voices.add(s.shots[0].id); val heard = ArrayList<Shot>(); val starts = ArrayList<Float>(); var stopped = 0
        s.wave = { Wave(List(WAVES) { i -> abs(sin(i * .21f) * sin(i * .73f + 1)).coerceIn(.04f, 1f) }, 23) }
        show(s, play = { x, from, at -> heard.add(x); starts.add(from); at(.4f); try { kotlinx.coroutines.awaitCancellation() } finally { stopped++ } })
        rule.mainClock.autoAdvance = false; change { s.gallery = true }; repeat(12) { pass(100); Thread.sleep(60) }; snap("voice-timeline")
        rule.onNode(hasContentDescription("with your voice", substring = true)).performClick(); repeat(10) { pass(100); Thread.sleep(60) }; snap("voice-close")
        rule.onNodeWithContentDescription("Play your voice").performClick(); pass(300); assertEquals(listOf(s.shots[0]), heard); snap("voice-playing")
        rule.onNodeWithContentDescription("Pause your voice").performClick(); pass(300); assertEquals(1, stopped); snap("voice-paused")
        rule.onNodeWithContentDescription("Play your voice").performClick(); pass(300)
        assertEquals(listOf(0f, .4f), starts) // it goes on where it was paused
        // the player on the Polaroid works the same voice as the round key
        fun tapPolaroid() { rule.onRoot().performTouchInput { val at = Offset(width * .17f, height * PLAYER_Y); down(at); up() }; pass(300); change {}; pass(100) }
        tapPolaroid(); assertEquals(2, stopped); rule.onNodeWithContentDescription("Play your voice").assertExists()
        tapPolaroid(); assertEquals(3, starts.size); rule.onNodeWithContentDescription("Pause your voice").assertExists()
        rule.onNodeWithContentDescription("Close").performClick(); pass(150); snap("voice-lowering"); repeat(8) { pass(100) }; assertEquals(3, stopped)
        rule.onAllNodes(hasContentDescription("Photo taken", substring = true)).onLast().performClick(); repeat(8) { pass(100) }
        rule.onNodeWithContentDescription("Save to your phone").assertExists(); rule.onNodeWithContentDescription("Play your voice").assertDoesNotExist()
    }
}

private const val PLAYER_Y = .693f // where the player is on the screen, up close
private const val SHUTTER = "Take a photo. Hold to add your voice"
