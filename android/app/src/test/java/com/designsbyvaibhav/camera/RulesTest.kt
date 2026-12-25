package com.designsbyvaibhav.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [35])
class RulesTest {
    private fun root() = Files.createTempDirectory("photos").toFile()
    private val grey = IntArray(PHOTO * PHOTO) { Color.GRAY }

    @Test fun `photos are still there after a restart, with their date and film`() {
        val dir = root(); val a = newShot(1_766_650_000_000, 19800, "Cool"); val b = newShot(1_766_650_009_000, -18000, "Mono")
        Store(dir).run { add(a, grey); add(b, grey) }
        assertEquals(listOf(b, a), Store(dir).all())
        val o = BitmapFactory.decodeFile(Store(dir).file(a).path)
        assertEquals(PHOTO, o.width); assertEquals(PHOTO, o.height)
        val e = androidx.exifinterface.media.ExifInterface(Store(dir).file(a))
        assertEquals("2025:12:25 13:36:40", e.getAttribute("DateTimeOriginal")); assertEquals("+05:30", e.getAttribute("OffsetTimeOriginal"))
    }

    @Test fun `an existing photo can't be replaced, and the store can't delete`() {
        val s = Store(root()); val a = newShot(1000, 0, "Classic"); s.add(a, grey); val before = s.file(a).readBytes()
        s.add(a, IntArray(PHOTO * PHOTO) { Color.RED }); assertArrayEquals(before, s.file(a).readBytes())
        val can = Store::class.java.declaredMethods.filter { java.lang.reflect.Modifier.isPublic(it.modifiers) && !it.isSynthetic }.map { it.name }.toSet()
        assertEquals(setOf("add", "all", "file"), can)
    }

    @Test fun `what is bright is what is saved, on every screen`() {
        for ((W, H) in listOf(346f to 610f, 1000f to 1900f, 700f to 700f, 1200f to 800f)) for (z in listOf(1f, 2f)) {
            val all = seen(1080f, 1440f, W, H, z); val q = square(W, H); val s = shot(1080f, 1440f, W, H, z); val k = W / all.w
            assertEquals(s.w, s.h, .01f); assertEquals(q.x, (s.x - all.x) * k, .1f); assertEquals(q.y, (s.y - all.y) * k, .1f)
            assertTrue(s.x >= -.01f && s.y >= -.01f && s.x + s.w <= 1080.01f && s.y + s.h <= 1440.01f)
        }
    }

    // a picture with a different colour in each corner, stored the way a sideways camera stores it
    @Test fun `photos are cut out upright, whichever way the camera sits`() {
        val W = 700f; val H = 700f // a square view shows the full width
        for (deg in listOf(0, 90, 180, 270)) {
            val up = Bitmap.createBitmap(1500, 2000, Bitmap.Config.ARGB_8888)
            for (y in 0 until 2000 step 1) { val row = IntArray(1500) { x -> if (y < 210) Color.BLACK else if (y >= 1710) Color.WHITE else if (y < 960) (if (x < 750) Color.RED else Color.GREEN) else if (x < 750) Color.BLUE else Color.YELLOW }; up.setPixels(row, 0, 1500, 0, y, 1500, 1) }
            val m = android.graphics.Matrix().apply { postRotate(-deg.toFloat()) }; val raw = Bitmap.createBitmap(up, 0, 0, 1500, 2000, m, false)
            val out = ByteArrayOutputStream(); raw.compress(Bitmap.CompressFormat.JPEG, 95, out)
            val px = cut(out.toByteArray(), deg, W, H, 1f)
            fun near(x: Int, y: Int, c: Int) { val p = px[y * PHOTO + x]; val far = abs(Color.red(p) - Color.red(c)) + abs(Color.green(p) - Color.green(c)) + abs(Color.blue(p) - Color.blue(c)); assertTrue("$deg at $x,$y: ${Integer.toHexString(p)}", far < 60) }
            // the middle 1500 of 2000, so y 250 to 1750
            near(100, 100, Color.RED); near(980, 100, Color.GREEN); near(100, 900, Color.BLUE); near(980, 900, Color.YELLOW); near(540, 1075, Color.WHITE)
        }
    }

    @Test fun `developing takes two minutes from the shutter, and the words follow`() {
        val s = newShot(1_000_000_000, 0, "Classic"); fun at(sec: Int) = developed(s, s.t + sec * 1000)
        assertEquals(0f, picture(at(14)), 0f); assertEquals(.22f, picture(at(54)), .001f); assertEquals(1f, picture(at(120)), 0f); assertEquals(0f, wash(at(120)), 0f)
        assertEquals("2 min left", left(at(0))); assertEquals("60 sec left", left(at(60))); assertEquals("50 sec left", left(at(70))); assertEquals("Almost there", left(at(112)))
        assertEquals("clock moved back", 1f, developed(s, s.t - 10 * DEVELOP), 0f); assertEquals(1f, developed(s, s.t + 3_600_000), 0f)
    }

    // the same photo through the web version, without grain (made by a script; skipped where it hasn't run)
    @Test fun `the films look the same as on the web`() {
        val dir = File(System.getProperty("shots") ?: return); if (!File(dir, "web0.png").exists()) return
        fun load(n: String) = BitmapFactory.decodeFile(File(dir, n).path).let { b -> IntArray(PHOTO * PHOTO).also { b.getPixels(it, 0, PHOTO, 0, 0, PHOTO, PHOTO) } }
        val src = load("in.png")
        FILMS.forEachIndexed { i, f ->
            val a = src.copyOf(); val t0 = System.nanoTime(); develop(a, PHOTO, f, 1, 0f, 0f); val ms = (System.nanoTime() - t0) / 1_000_000; val b = load("web$i.png")
            var sum = 0L; var most = 0; for (p in a.indices) for (sh in listOf(16, 8, 0)) { val d = abs((a[p] shr sh and 255) - (b[p] shr sh and 255)); sum += d; if (d > most) most = d }
            println("LOOK ${f.name}: mean ${sum / 3.0 / a.size} max $most, $ms ms"); assertTrue(sum / 3.0 / a.size < 1.5)
        }
    }

    @Test fun `a copy waits until the photo has developed, and is made once`() {
        val c = RuntimeEnvironment.getApplication(); val s = Store(c.filesDir); val now = System.currentTimeMillis()
        s.add(newShot(now, 0, "Classic"), grey); assertTrue(Copies.run(c)); assertFalse(File(c.filesDir, "copied.txt").exists())
        val old = newShot(now - 2 * DEVELOP, 0, "Classic"); s.add(old, grey); Copies.run(c); Copies.run(c)
        assertEquals(old.id + "\n", File(c.filesDir, "copied.txt").readText())
        assertEquals(2, s.all().size)
    }
}
