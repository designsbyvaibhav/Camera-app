package com.designsbyvaibhav.camera

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val FOLDER = "Polaroid"

private fun put(context: Context, name: String, t: Long, write: (OutputStream) -> Unit) {
    val r = context.contentResolver
    val v = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
        put(MediaStore.Images.Media.DATE_TAKEN, t); put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val to = checkNotNull(r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v))
    try {
        checkNotNull(r.openOutputStream(to)).use(write)
        r.update(to, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        r.delete(to, null, null) // the unfinished copy, never the photo in the app
        throw e
    }
}

// Every photo is also copied to the phone's gallery, as a safety net. That happens once it has
// developed, so the gallery doesn't give the picture away. The photo in the app stays as it is.
object Copies {
    private fun done(c: Context) = File(c.filesDir, "copied.txt")

    @Synchronized fun run(c: Context): Boolean {
        val store = Store(c.filesDir); val list = done(c); val have = if (list.exists()) list.readLines().toSet() else emptySet()
        val now = System.currentTimeMillis(); var waiting = false
        for (s in store.all().asReversed()) {
            if (s.id in have) continue
            if (now - s.t in 0 until DEVELOP) { waiting = true; continue }
            try { put(c, "polaroid-${s.id}.jpg", s.t) { o -> store.file(s).inputStream().use { it.copyTo(o) } }; list.appendText(s.id + "\n") }
            catch (e: Exception) { /* tried again the next time the app opens */ }
        }
        return waiting
    }

    fun later(c: Context) {
        c.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(1, ComponentName(c, CopyJob::class.java))
            .setMinimumLatency(DEVELOP + 5000).setOverrideDeadline(DEVELOP + 60_000).build())
    }
}

class CopyJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        Thread { val again = Copies.run(applicationContext); jobFinished(p, false); if (again) Copies.later(applicationContext) }.start()
        return true
    }
    override fun onStopJob(p: JobParameters) = true
}

// The finished Polaroid, frame, date and time included, in the timeline's proportions.
fun framed(picture: Bitmap, date: String, time: String, face: Typeface): Bitmap {
    val n = picture.width; val u = n / 195f; val side = 13.5f * u; val strip = 49 * u
    val out = Bitmap.createBitmap((n + 2 * side).roundToInt(), (side + n + strip).roundToInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(out); c.drawColor(Color.WHITE)
    c.save(); c.clipPath(Path().apply { addRoundRect(side, side, side + n, side + n, 4 * u, 4 * u, Path.Direction.CW) }); c.drawBitmap(picture, side, side, null); c.restore()
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textAlign = Paint.Align.CENTER }
    fun line(words: String, size: Float, colour: Int, at: Float) {
        p.textSize = size; p.color = colour; val m = p.fontMetrics
        c.drawText(words, out.width / 2f, side + n + strip * at - (m.ascent + m.descent) / 2, p)
    }
    line(date, 17 * u, 0xFF2A2A2F.toInt(), .35f); line(time, 17 * .7f * u, 0xFF6F6F78.toInt(), .7f)
    return out
}

fun keep(c: Context, s: Shot, date: String, time: String) {
    val b = BitmapFactory.decodeFile(Store(c.filesDir).file(s).path)
    val f = framed(b, date, time, c.resources.getFont(R.font.barlow_medium))
    put(c, "polaroid-frame-${s.id}.jpg", s.t) { check(f.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
}
