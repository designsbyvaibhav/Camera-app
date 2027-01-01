package com.designsbyvaibhav.camera

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [35])
class RulesTest {
    private fun root() = Files.createTempDirectory("photos").toFile()
    private val grey = IntArray(1080 * 1080) { Color.GRAY }

    @Test fun `photos are still there after a restart, with their date and film`() {
        val dir = root(); val a = newShot(1_766_650_000_000, 19800, "Cool"); val b = newShot(1_766_650_009_000, -18000, "Mono")
        Store(dir).run { add(a, grey); add(b, grey) }
        assertEquals(listOf(b, a), Store(dir).all())
        val o = BitmapFactory.decodeFile(Store(dir).file(a).path)
        assertEquals(1080, o.width); assertEquals(1080, o.height)
        val e = androidx.exifinterface.media.ExifInterface(Store(dir).file(a))
        assertEquals("2025:12:25 13:36:40", e.getAttribute("DateTimeOriginal")); assertEquals("+05:30", e.getAttribute("OffsetTimeOriginal"))
    }

    @Test fun `an existing photo can't be replaced, and the store can't delete`() {
        val s = Store(root()); val a = newShot(1000, 0, "Classic"); s.add(a, grey); val before = s.file(a).readBytes()
        s.add(a, IntArray(1080 * 1080) { Color.RED }); assertArrayEquals(before, s.file(a).readBytes())
        val can = Store::class.java.declaredMethods.filter { java.lang.reflect.Modifier.isPublic(it.modifiers) && !it.isSynthetic }.map { it.name }.toSet()
        assertEquals(setOf("add", "all", "file"), can)
    }

    @Test fun `a poster is an A4 sheet at 300 dots per inch, and long words still fit`() {
        val face = RuntimeEnvironment.getApplication().resources.getFont(R.font.handwriting); val ten = "We drove out to the lighthouse and it was closed, of course. But this old man let us in through the side gate. The wind was so loud. I want to remember how the air tasted."
        val src = System.getProperty("shots")?.let { File(it, "in0.png") }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } ?: Bitmap.createBitmap(grey, 1080, 1080, Bitmap.Config.ARGB_8888)
        for ((name, words) in listOf("short" to "Hello, sea!", "ten" to ten, "most" to (ten + " " + ten + " " + ten).take(WORDS_MOST))) {
            assertTrue(name, wordsTall(words, face) <= 1f)
            val p = poster(src, "26 December 2026", "7:12 pm", words, face); assertEquals(2480, p.width); assertTrue(abs(p.height - 3508) <= 1); val f = printable(p)
            System.getProperty("shots")?.let { File(it, "poster-$name.jpg").writeBytes(f) }
            assertEquals("JFIF", String(f, 6, 4)); assertEquals(listOf(1, 1, 44, 1, 44), f.slice(13..17).map { it.toInt() }) // 300 = 1 * 256 + 44
            assertEquals(2480, BitmapFactory.decodeByteArray(f, 0, f.size).width)
        }
    }

    @Test fun `words are remembered next to their voice, and are no voice themselves`() {
        val v = Voices(root()); v.file("a").writeText("sound"); assertNull(v.words("a")); v.write("a", Said("One", false)); assertFalse(v.words("a")!!.whole); v.write("a", Said("One two", true)); v.write("a", Said("One", false)); assertEquals("One two", v.words("a")!!.words); assertTrue(v.words("a")!!.whole); assertEquals(listOf("a"), v.all()); assertEquals("sound", v.file("a").readText())
    }

    @Test fun `speech is made ready to be written down`() {
        assertEquals("So we went. It was closed.", tidy(listOf(" so we went. ", "It was  closed"))); assertNull(tidy(listOf(" "))); assertEquals("Really?", tidy(listOf("really?")))
        val india = java.util.Locale("en", "IN"); assertEquals("en-IN", english(listOf("de-DE", "en-US", "en-IN"), india)); assertEquals("en-US", english(listOf("en-GB", "en-US"), india)); assertNull(english(listOf("hi-IN"), india))
        val s = slower(ShortArray(88_200) { (3000 * kotlin.math.sin(it / 2 * 2 * Math.PI * 440 / 44_100)).toInt().toShort() }, 2, 44_100) // one second of a quiet tone, in stereo
        assertEquals(16_000, s.size); assertTrue(s.max() in 20_000..29_100); assertEquals(880, (1 until s.size).count { (s[it] >= 0) != (s[it - 1] >= 0) }, 4)
    }
    private fun assertEquals(a: Int, b: Int, off: Int) = assertTrue("$b", abs(a - b) <= off)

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
            val n = across(px); assertEquals("not enlarged, not shrunk", 1500, n)
            fun near(x: Int, y: Int, c: Int) { val p = px[y * n + x]; val far = abs(Color.red(p) - Color.red(c)) + abs(Color.green(p) - Color.green(c)) + abs(Color.blue(p) - Color.blue(c)); assertTrue("$deg at $x,$y: ${Integer.toHexString(p)}", far < 60) }
            // the middle 1500 of 2000, so y 250 to 1750
            near(138, 138, Color.RED); near(1361, 138, Color.GREEN); near(138, 1250, Color.BLUE); near(1361, 1250, Color.YELLOW); near(750, 1493, Color.WHITE)
        }
    }

    @Test fun `developing takes a minute and a half from the shutter`() {
        val s = newShot(1_000_000_000, 0, "Classic"); fun at(sec: Int) = developed(s, s.t + sec * 1000)
        assertEquals(0f, picture(at(10)), 0f); assertEquals(.22f, picture(at(40)), .01f); assertTrue(at(89) < 1f); assertEquals(1f, picture(at(90)), 0f); assertEquals(0f, wash(at(90)), 0f)
        assertEquals("clock moved back", 1f, developed(s, s.t - 10 * DEVELOP), 0f); assertEquals(1f, developed(s, s.t + 3_600_000), 0f)
    }

    @Test fun `there are two films, and Warm has the colours that were measured`() {
        assertEquals(listOf("Mono", "Warm"), FILMS.map { it.name }); val warm = FILMS[1]
        val cube = File("../../docs/warm.cube").readLines().filter { it.isNotEmpty() && it[0].isDigit() }.map { l -> l.split(" ").map { it.toFloat() * 255 } }
        assertEquals(STEPS * STEPS * STEPS, cube.size)
        // every colour of the table, and the ones halfway between two
        val px = IntArray(64 * 64); for (i in cube.indices) px[i] = Color.rgb((i % 13 * 21.25f + .5f).toInt(), (i / 13 % 13 * 21.25f + .5f).toInt(), (i / 169 * 21.25f + .5f).toInt())
        develop(px, 64, warm, 1, 0f, 0f)
        for (i in cube.indices) { val p = px[i]; for ((c, v) in listOf(Color.red(p), Color.green(p), Color.blue(p)).withIndex()) assertTrue("$i: $v, not ${cube[i][c]}", abs(v - cube[i][c]) <= 2.6f) }
        // no darker edges, no glow, no light in the corner: one colour stays one colour
        val flat = IntArray(64 * 64) { Color.rgb(10, 53, 180) }; develop(flat, 64, warm, 1, 0f, 0f); assertEquals(1, flat.toSet().size)
        // grain grows with the brightness, as in that edit: about 4 at full white
        fun grainOf(v: Int): Double { val g = IntArray(1220 * 1220) { Color.rgb(v, v, v) }; develop(g, 1220, warm, 1); val l = g.map { Color.green(it).toDouble() }; val m = l.average(); return kotlin.math.sqrt(l.sumOf { (it - m) * (it - m) } / l.size) / (m / 255) }
        val dark = grainOf(60); val bright = grainOf(170); println("GRAIN $dark $bright"); assertEquals(4.0, dark, .5); assertEquals(4.0, bright, .5)
    }

    // For looking at the films: every picture in <shots>/try goes through every film
    @Test fun films() {
        val dir = File(System.getProperty("shots") ?: return, "try")
        for (f in dir.listFiles { x -> x.name.startsWith("in-") } ?: return) for (film in FILMS) {
            val b = BitmapFactory.decodeFile(f.path); val n = b.width; val px = IntArray(n * n); b.getPixels(px, 0, n, 0, 0, n, n)
            develop(px, n, film, 1)
            File(dir, "${film.name}-${f.name}").outputStream().use { Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun `a full size photo keeps its detail`() { for (film in FILMS) {
        val px = IntArray(PHOTO * PHOTO) { if (it % PHOTO / 2 % 2 == 0) Color.rgb(90, 90, 90) else Color.rgb(170, 170, 170) }
        val t0 = System.nanoTime(); develop(px, PHOTO, film, 1); println("TOOK ${film.name} ${(System.nanoTime() - t0) / 1_000_000} ms")
        val y = PHOTO / 2; fun line(from: Int) = (from until PHOTO step 4).map { Color.green(px[y * PHOTO + it]) }.average()
        assertTrue("fine lines are still there", line(2) - line(0) > 60)
        val s = Store(root()); val shot = newShot(1000, 0, film.name); s.add(shot, px); assertEquals(PHOTO, BitmapFactory.decodeFile(s.file(shot).path).width)
    } }

    @Test fun `a photo only reaches the phone's gallery when it is saved, and stays in the app`() {
        val c = RuntimeEnvironment.getApplication(); val pictures = ArrayList<ContentValues>()
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, object : ContentProvider() {
            override fun onCreate() = true
            override fun insert(u: Uri, v: ContentValues?): Uri { pictures.add(ContentValues(v)); return Uri.withAppendedPath(u, "1") }
            override fun update(u: Uri, v: ContentValues?, w: String?, a: Array<String>?) = 1
            override fun delete(u: Uri, w: String?, a: Array<String>?) = 0
            override fun query(u: Uri, p: Array<String>?, w: String?, a: Array<String>?, o: String?) = null
            override fun getType(u: Uri) = null
        })
        val out = ByteArrayOutputStream(); shadowOf(c.contentResolver).registerOutputStream(Uri.withAppendedPath(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), "1"), out)
        val s = Store(c.filesDir); val a = newShot(1000, 0, "Classic"); val b = newShot(2000, 0, "Cool"); s.add(a, grey); s.add(b, grey)
        assertTrue(s.file(a).path.startsWith(c.dataDir.path)); assertEquals(0, pictures.size)
        keep(c, a, "1 Jan", "12:00")
        assertEquals(listOf("polaroid-frame-${a.id}.jpg"), pictures.map { it.getAsString(MediaStore.Images.Media.DISPLAY_NAME) })
        System.getProperty("shots")?.let { File(it, "saved.jpg").writeBytes(out.toByteArray()) }
        assertTrue(out.size() > 0); assertEquals(listOf(b, a), s.all())
    }

    @Test fun `uninstalling takes the photos along, and nothing copies them in the background`() {
        val c = RuntimeEnvironment.getApplication()
        val info = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_SERVICES)
        assertTrue(info.services.orEmpty().none { it.name.startsWith("com.designsbyvaibhav") })
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("android:hasFragileUserData=\"false\"" in manifest); assertTrue("android:allowBackup=\"false\"" in manifest)
    }

    @Test fun `a voice is kept with its photo, but a slow tap leaves nothing behind`() {
        val c = RuntimeEnvironment.getApplication(); val v = Voices(c.filesDir); val r = Recorder(c, v)
        fun record(id: String, ms: Long): Boolean {
            val go = LinkedBlockingQueue<Boolean>(); r.start(id) { go.add(it) }; assertTrue(go.poll(5, TimeUnit.SECONDS)!!)
            v.part(id).writeText("sound"); SystemClock.sleep(ms); r.stop { x, kept -> assertEquals(id, x); go.add(kept) }; return go.poll(5, TimeUnit.SECONDS)!!
        }
        assertFalse(record("tap", 100)); assertFalse(v.part("tap").exists()); assertEquals(emptyList<String>(), v.all())
        assertTrue(record("a", 1000)); assertEquals(listOf("a"), Voices(c.filesDir).all()); assertEquals("sound", v.file("a").readText())
        assertTrue(v.file("a").path.startsWith(c.dataDir.path))
    }

    @Test fun `the camera and microphone are asked for together when the app opens, the microphone only once`() {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        fun asked(): List<String> = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get().let { shadowOf(it).lastRequestedPermission?.requestedPermissions?.toList().orEmpty() }
        val camera = android.Manifest.permission.CAMERA; val microphone = android.Manifest.permission.RECORD_AUDIO
        app.denyPermissions(camera, microphone)
        assertEquals(listOf(camera, microphone), asked()); assertEquals(listOf(camera), asked())
    }

    @Test fun `someone who updates is asked for the microphone too`() {
        shadowOf(RuntimeEnvironment.getApplication()).run { grantPermissions(android.Manifest.permission.CAMERA); denyPermissions(android.Manifest.permission.RECORD_AUDIO) }
        val a = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
        assertEquals(listOf(android.Manifest.permission.RECORD_AUDIO), shadowOf(a).lastRequestedPermission.requestedPermissions.toList())
    }
}
