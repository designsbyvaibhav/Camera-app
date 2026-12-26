package com.designsbyvaibhav.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.toArgb
import java.io.OutputStream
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

// The finished Polaroid, frame, date and time included, with the same proportions as in the gallery.
fun framed(picture: Bitmap, date: String, time: String, face: Typeface): Bitmap {
    val w = picture.width / (1 - 2 * SIDE)
    val out = Bitmap.createBitmap(w.roundToInt(), (w * TALL).roundToInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(out); c.drawColor(PAPER.toArgb()); c.drawBitmap(picture, w * SIDE, w * HEAD, null)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textAlign = Paint.Align.CENTER; color = PEN.toArgb() }
    fun line(words: String, size: Float, space: Float, at: Float) {
        p.textSize = w * size; p.letterSpacing = space; val m = p.fontMetrics
        c.drawText(words, w / 2, w * (TALL - STRIP + STRIP * at) - (m.ascent + m.descent) / 2, p)
    }
    line(date, DATE_SIZE, 0f, DATE_AT); line(time, TIME_SIZE, TIME_SPACE, TIME_AT)
    return out
}

// These two are the only way a photo gets into the phone's gallery: when someone presses save on it.
fun keepPoster(c: Context, s: Shot, date: String, time: String, words: String) {
    val b = BitmapFactory.decodeFile(Store(c.filesDir).file(s).path); val f = printable(poster(b, date, time, words, c.resources.getFont(R.font.handwriting)))
    put(c, "polaroid-poster-${s.id}.jpg", s.t) { it.write(f) }
}
fun keep(c: Context, s: Shot, date: String, time: String) {
    val b = BitmapFactory.decodeFile(Store(c.filesDir).file(s).path)
    val f = framed(b, date, time, c.resources.getFont(R.font.handwriting))
    put(c, "polaroid-frame-${s.id}.jpg", s.t) { check(f.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
}
