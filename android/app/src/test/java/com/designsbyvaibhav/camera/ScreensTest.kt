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
    private fun show(s: State, zoom: (Float) -> Unit = {}, shoot: () -> Boolean = { true }, keep: (Shot) -> Unit = {}) =
        rule.setContent { view = androidx.compose.ui.platform.LocalView.current; App(s, null, null, zoom, { shoot() }, { keep(it) }) }
    private fun change(f: () -> Unit) { rule.runOnUiThread { f(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() } }
    private fun snap(name: String) { val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }; if (dir != null) File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    private fun state(vararg ages: Long): State {
        val s = State(Store(Files.createTempDirectory("s").toFile())); val now = System.currentTimeMillis(); clock = { now }
        val src = dir?.let { File(it, "in.png") }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        ages.forEachIndexed { i, a ->
            val shot = newShot(now - a, 0, FILMS[i % 4].name); val px = IntArray(PHOTO * PHOTO) { Color.rgb(200, 150, 90) }
            src?.getPixels(px, 0, PHOTO, 0, 0, PHOTO, PHOTO); develop(px, PHOTO, FILMS[i % 4], 1); s.store.add(shot, px); s.shots.add(shot)
        }
        return s
    }
    private val day = 86_400_000L
    private fun pass(ms: Long) { rule.mainClock.advanceTimeBy(ms) }

    @Test fun camera() {
        val s = state(); var took = 0
        show(s, shoot = { took++; true })
        change { s.live = true }; rule.waitForIdle(); snap("camera")
        rule.onNodeWithContentDescription("Take a photo").performClick(); assertEquals(1, took)
        rule.onNodeWithContentDescription("Open the gallery").performClick(); rule.waitForIdle(); assertTrue(s.gallery); snap("empty")
        rule.onNodeWithContentDescription("Back to camera").performClick(); rule.waitForIdle(); assertFalse(s.gallery)
    }

    @Test fun shutterAnimation() {
        val s = state(); var zoom = 1f
        show(s, zoom = { zoom = it })
        change { s.live = true }; rule.waitForIdle()
        rule.onNodeWithContentDescription("Zoom in").performTouchInput { down(center); up() }; rule.waitForIdle(); assertEquals(1.25f, zoom, .001f)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Take a photo").performClick(); for (i in 1..4) { pass(130); snap("fly$i") }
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
}
