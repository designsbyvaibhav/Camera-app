package com.designsbyvaibhav.camera

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// A photo keeps the date and time of the place it was taken, also after travelling.
data class Shot(val id: String, val t: Long, val offset: Int, val film: String) {
    val whenTaken: LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(t), ZoneOffset.ofTotalSeconds(offset))
    val file get() = "$id.jpg"
}

fun newShot(t: Long, offset: Int, film: String) = Shot("${t}_${offset}_${film}_${(0..0xFFFFFF).random().toString(16)}", t, offset, film)

// how many pixels wide a square picture is
fun across(px: IntArray) = kotlin.math.sqrt(px.size.toDouble()).toInt()

// Where the photos live: as files in the app's own storage. The name of a file holds its date and film.
//
// THE ONE RULE THAT NEVER CHANGES: no photo is ever deleted. This class can add photos and read
// them, and nothing else. Do not add a way to delete, overwrite or clear them.
class Store(root: File) {
    private val dir = File(root, "photos").apply { mkdirs() }

    fun file(s: Shot) = File(dir, s.file)

    // px: the finished photo. When this returns, it is safely on the phone.
    fun add(s: Shot, px: IntArray) {
        val to = file(s)
        if (to.exists()) return
        val part = File(dir, "${s.id}.part")
        val b = Bitmap.createBitmap(px, across(px), across(px), Bitmap.Config.ARGB_8888)
        FileOutputStream(part).use { check(b.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) }
        b.recycle()
        try {
            val zone = ZoneOffset.ofTotalSeconds(s.offset).id.let { if (it == "Z") "+00:00" else it }
            ExifInterface(part).apply {
                setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, s.whenTaken.format(DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")))
                setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, zone)
                saveAttributes()
            }
        } catch (e: Exception) { /* the photo matters more than its label */ }
        FileOutputStream(part, true).use { it.fd.sync() }
        check(part.renameTo(to)) { "not saved" }
    }

    fun all(): List<Shot> = (dir.list() ?: emptyArray()).filter { it.endsWith(".jpg") }.mapNotNull {
        val p = it.removeSuffix(".jpg").split("_")
        try { Shot(it.removeSuffix(".jpg"), p[0].toLong(), p[1].toInt(), p[2]) } catch (e: Exception) { null }
    }.sortedByDescending { it.t }
}
