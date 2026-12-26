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
import java.io.File
import java.nio.file.Files

// Draws the real screens. With -Dshots=<folder> the pictures are kept there to look at.
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots")?.let(::File)
    private lateinit var view: android.view.View
    private fun show(s: State, zoom: (Float) -> Unit = {}, shoot: (Boolean) -> Boolean = { true }, keep: (Shot) -> Unit = {}, endVoice: () -> Unit = {}, play: suspend (Shot, (Float) -> Unit) -> Unit = { _, _ -> }) =
        rule.setContent { view = androidx.compose.ui.platform.LocalView.current; App(s, null, null, zoom, { _, voice -> shoot(voice) }, { keep(it) }, endVoice, play) }
    private fun change(f: () -> Unit) { rule.runOnUiThread { f(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() } }
    private fun snap(name: String) { val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }; if (dir != null) File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    private fun state(vararg ages: Long): State {
        val s = State(Store(Files.createTempDirectory("s").toFile())); val now = System.currentTimeMillis(); clock = { now }
        val src = dir?.let { File(it, "in.png") }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        ages.forEachIndexed { i, a ->
            val shot = newShot(now - a, 0, FILMS[i % 4].name); val px = IntArray(1080 * 1080) { Color.rgb(200, 150, 90) }
            (dir?.let { File(it, "in$i.png") }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } ?: src)?.getPixels(px, 0, 1080, 0, 0, 1080, 1080); develop(px, 1080, FILMS[i % 4], 1); s.store.add(shot, px); s.shots.add(shot)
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
        val s = state(65_000, 100_000, 3_600_000, 5 * day, 5 * day + 60_000); var kept: Shot? = null
        show(s, keep = { kept = it })
        rule.mainClock.autoAdvance = false; change { s.gallery = true }
        repeat(12) { pass(100); Thread.sleep(60) }; snap("timeline")
        rule.onAllNodes(hasContentDescription("Photo taken", substring = true)).onFirst().performClick()
        pass(180); snap("lifting"); repeat(10) { pass(100); Thread.sleep(60) }; snap("close")
        rule.onNodeWithContentDescription("Save to your phone").performClick(); pass(100); assertEquals(s.shots[2], kept)
        rule.onNodeWithContentDescription("Close").performClick(); repeat(8) { pass(100) }
        rule.onNodeWithContentDescription("Save to your phone").assertDoesNotExist()
        rule.onNodeWithContentDescription("Cards").performClick(); repeat(8) { pass(100); Thread.sleep(60) }; snap("cards")
    }

    @Test fun developingCantBeSavedYet() {
        val s = state(30_000); var kept = false
        show(s, keep = { kept = true })
        rule.mainClock.autoAdvance = false; change { s.gallery = true }; pass(900)
        rule.onNodeWithContentDescription("Photo still developing").performClick(); pass(900)
        rule.onNodeWithContentDescription("Save to your phone").performClick(); pass(600)
        assertFalse(kept); assertTrue(s.message!!.startsWith("Still developing")); snap("notyet")
    }

    @Test fun `a tap takes a photo, holding also records until it is let go`() {
        val s = state(); val took = ArrayList<Boolean>(); var ended = 0
        show(s, shoot = { took.add(it); if (it) s.recording = true; true }, endVoice = { ended++; s.recording = false })
        change { s.live = true }; rule.waitForIdle(); rule.mainClock.autoAdvance = false; val key = rule.onNodeWithContentDescription(SHUTTER)
        key.performTouchInput { down(center) }; pass(100); key.performTouchInput { up() }; pass(1000)
        assertEquals(listOf(false), took); assertEquals(0, ended)
        key.performTouchInput { down(center) }; pass(300); assertEquals(1, took.size); pass(7500); snap("recording")
        assertEquals(listOf(false, true), took); assertEquals(0, ended)
        key.performTouchInput { up() }; pass(100); assertEquals(1, ended); assertEquals(2, took.size)
        key.performTouchInput { down(center) }; pass(VOICE_MOST * 1000L + 2000); assertFalse(s.recording); key.performTouchInput { up() }; pass(100)
        assertEquals(3, took.size)
    }

    @Test fun `a voice can be heard up close, and stops when the Polaroid goes back`() {
        val s = state(3_600_000, 5 * day); s.voices.add(s.shots[0].id); val heard = ArrayList<Shot>(); var stopped = 0
        show(s, play = { x, at -> heard.add(x); at(.4f); try { kotlinx.coroutines.awaitCancellation() } finally { stopped++ } })
        rule.mainClock.autoAdvance = false; change { s.gallery = true }; repeat(12) { pass(100); Thread.sleep(60) }; snap("voice-timeline")
        rule.onNode(hasContentDescription("with your voice", substring = true)).performClick(); repeat(10) { pass(100); Thread.sleep(60) }; snap("voice-close")
        rule.onNodeWithContentDescription("Play your voice").performClick(); pass(300); assertEquals(listOf(s.shots[0]), heard); snap("voice-playing")
        rule.onNodeWithContentDescription("Stop your voice").performClick(); pass(300); assertEquals(1, stopped)
        rule.onNodeWithContentDescription("Play your voice").performClick(); pass(300)
        rule.onNodeWithContentDescription("Close").performClick(); repeat(8) { pass(100) }; assertEquals(2, stopped)
        rule.onAllNodes(hasContentDescription("Photo taken", substring = true)).onLast().performClick(); repeat(8) { pass(100) }
        rule.onNodeWithContentDescription("Save to your phone").assertExists(); rule.onNodeWithContentDescription("Play your voice").assertDoesNotExist()
    }

    private fun looks(k: Int) {
        look = k; val s = state(); val r = kotlin.random.Random(4)
        show(s, shoot = { if (it) s.recording = true; true }, endVoice = { s.recording = false })
        change { s.live = true }; rule.mainClock.autoAdvance = false; pass(3000); snap("look$k-0"); val key = rule.onNodeWithContentDescription(SHUTTER)
        key.performTouchInput { down(center) }; pass(320); snap("look$k-1"); pass(48)
        for (i in 0..150) {
            if (i < 8 || i % 4 == 0 && i < 24) snap("look$k-f%03d".format(i)); if (i in 60..119 step 2) snap("look$k-w%03d".format(i))
            pass(64); val v = i * .064; val talk = kotlin.math.abs(kotlin.math.sin(v * 2.1)) * kotlin.math.abs(kotlin.math.sin(v * 7.3 + 1)); change { s.levels.add((.08 + .9 * talk * (.55 + .45 * r.nextDouble())).toFloat()) }
        }
        snap("look$k-2"); key.performTouchInput { up() }; for (i in 0..5) { pass(64); snap("look$k-z$i") }; look = 0
    }
    @Test fun look0() = looks(0)
    @Test fun look1() = looks(1)
    @Test fun look2() = looks(2)
}

private const val SHUTTER = "Take a photo. Hold to add your voice"
