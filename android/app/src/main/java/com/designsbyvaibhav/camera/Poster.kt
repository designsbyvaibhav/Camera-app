package com.designsbyvaibhav.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.roundToInt

// An A4 sheet to print: the date and time, the photo, and what was said with it (REF-010 in docs/plan.md).
// It is laid out on a sheet of 1240 by 1754; at 2480 wide it has 300 dots per inch, sharp in print.
const val SHEET = 1240f; const val A4 = 2480; const val WORDS_MOST = 500
private const val PHOTO_WIDE = 540f; private const val PHOTO_X = 620f; private const val PHOTO_Y = 960f
private const val WORDS_WIDE = 530f; private const val WORDS_X = 335f; private const val WORDS_END = 1078f; private const val WORDS_TALL = 750f
private const val DATE_LINE = 150f; private const val DATE_WIDE = 840f // the date and time are those of a Polaroid this wide
private val SHEET_PAPER = 0xFFDDDCD8.toInt()

// the words, as big as they fit
private fun block(words: String, face: Typeface): StaticLayout {
    val p = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply { typeface = face; color = PEN.toArgb(); style = Paint.Style.FILL_AND_STROKE; strokeWidth = .7f }
    var size = 55f
    while (true) {
        p.textSize = size; val m = p.fontMetrics; val t = "“$words”"
        val l = StaticLayout.Builder.obtain(t, 0, t.length, p, WORDS_WIDE.toInt()).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
            .setBreakStrategy(if (words.length < 300) Layout.BREAK_STRATEGY_BALANCED else Layout.BREAK_STRATEGY_SIMPLE).setLineSpacing(size * 1.42f - (m.descent - m.ascent), 1f).build()
        if (l.height <= WORDS_TALL || size <= 20f) return l
        size -= 1f
    }
}
fun wordsTall(words: String, face: Typeface) = block(words, face).height / WORDS_TALL

fun poster(picture: Bitmap, date: String, time: String, words: String, face: Typeface, width: Int = A4): Bitmap {
    val out = Bitmap.createBitmap(width, (width * 297 / 210f).roundToInt(), Bitmap.Config.ARGB_8888); val c = Canvas(out); c.drawColor(SHEET_PAPER)
    if (width >= SHEET) { // the grain of the paper; on something smaller it can't be seen
        val r = java.util.SplittableRandom(4); val n = 256; val px = IntArray(n * n) { val v = r.nextInt(16); if (r.nextInt(2) == 0) v shl 24 else (v shl 24) or 0xFFFFFF }
        c.drawPaint(Paint().apply { shader = BitmapShader(Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888), android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT) })
    }
    c.scale(width / SHEET, width / SHEET)
    c.drawBitmap(picture, null, RectF(PHOTO_X, PHOTO_Y, PHOTO_X + PHOTO_WIDE, PHOTO_Y + PHOTO_WIDE), Paint(Paint.FILTER_BITMAP_FLAG))
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply { typeface = face; textAlign = Paint.Align.CENTER; color = PEN.toArgb(); style = Paint.Style.FILL_AND_STROKE; strokeWidth = .6f }
    fun line(t: String, size: Float, space: Float, y: Float) { p.textSize = DATE_WIDE * size; p.letterSpacing = space; val m = p.fontMetrics; c.drawText(t, SHEET / 2, y - (m.ascent + m.descent) / 2, p) }
    line(date, DATE_SIZE, 0f, DATE_LINE); line(time, TIME_SIZE, TIME_SPACE, DATE_LINE + DATE_WIDE * STRIP * (TIME_AT - DATE_AT))
    if (words.isBlank()) return out
    val b = block(words.trim(), face)
    c.save(); c.rotate(-8f, WORDS_X, WORDS_END - b.height / 2f); c.translate(WORDS_X - WORDS_WIDE / 2, WORDS_END - b.height); b.draw(c); c.restore()
    // from the words, once around, to the photo
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PEN.toArgb(); style = Paint.Style.STROKE; strokeWidth = 3f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    c.drawPath(android.graphics.Path().apply {
        moveTo(262f, 1112f); cubicTo(320f, 1172f, 395f, 1200f, 452f, 1203f); cubicTo(520f, 1206f, 566f, 1190f, 557f, 1163f)
        cubicTo(547f, 1138f, 490f, 1143f, 476f, 1172f); cubicTo(460f, 1208f, 505f, 1262f, 604f, 1256f)
        moveTo(584f, 1237f); quadTo(596f, 1249f, 604f, 1256f); quadTo(592f, 1263f, 580f, 1275f)
    }, ink)
    return out
}

// As a file for the printer. The size of the sheet is written in it, so that it comes out as A4.
fun printable(b: Bitmap): ByteArray {
    val out = ByteArrayOutputStream(); check(b.compress(Bitmap.CompressFormat.JPEG, 95, out)); val f = out.toByteArray()
    if (f.size > 18 && String(f, 6, 4, Charsets.US_ASCII) == "JFIF") { val dots = (b.width * 25.4f / 210).roundToInt(); f[13] = 1; for (i in listOf(14, 16)) { f[i] = (dots shr 8).toByte(); f[i + 1] = dots.toByte() } }
    return f
}

// a poster, drawn again when its words change
@Composable
fun posterOf(s: State, x: Shot, words: String, width: Int): ImageBitmap? {
    val c = LocalContext.current
    val picture by produceState<Bitmap?>(null, x.id) { value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(s.store.file(x).path, BitmapFactory.Options().apply { inSampleSize = if (width < 400) 4 else 1 }) } }
    var out by remember(x.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(picture, words) { val p = picture ?: return@LaunchedEffect; if (out != null) delay(60); out = withContext(Dispatchers.Default) { poster(p, x.date, x.time, words, c.resources.getFont(R.font.handwriting), width).asImageBitmap() } }
    return out
}
@Composable
fun Sheet(b: ImageBitmap?, modifier: Modifier) = Spacer(modifier.drawBehind {
    shadow(0f, 10f, 22f, -8f, Color(0x402A2A3A), 0f); shadow(0f, 1.5f, 3.5f, 0f, Color(0x472A2A3A), 0f)
    if (b == null) drawRect(Color(SHEET_PAPER)) else drawImage(b, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()), filterQuality = FilterQuality.High)
})

// Where a poster is made: the phone writes down what was said, and it goes on the poster as it is.
@Composable
fun PosterScreen(s: State, x: Shot, playKey: @Composable (Modifier) -> Unit, close: () -> Unit) {
    var words by remember { mutableStateOf("") }; var note by remember { mutableStateOf("Writing down what you said…") }; var busy by remember { mutableStateOf(true) }; var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }; val a by animateFloatAsState(if (shown) 1f else 0f, tween(if (s.still) 0 else 260)); LaunchedEffect(Unit) { shown = true }
    LaunchedEffect(x.id) {
        val h = s.hear(x.id); busy = false
        h.words?.let { words = it.take(WORDS_MOST); s.write(x.id, words) }
        note = if (h.words != null) "" else if (h.coming) "Your phone is still learning English. Try again later." else "Couldn’t make out the words."
    }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = a }.drawBehind { body() }.clickable(null, null) {}.safeDrawingPadding().padding(start = 20.dp, end = 20.dp, top = 64.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Sheet(posterOf(s, x, words, 1000), Modifier.aspectRatio(210 / 297f).semantics { contentDescription = if (words.isEmpty()) "Your poster" else "Your poster: $words" })
        }
        // its room stays when it is empty, so that the poster doesn't move
        BasicText(note, Modifier.padding(vertical = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = TextStyle(MUTE, 14.sp, fontFamily = TEXT, textAlign = TextAlign.Center, lineHeight = 19.sp))
        Box(Modifier.fillMaxWidth()) {
            playKey(Modifier.align(Alignment.CenterStart))
            Round("Close", Modifier.align(Alignment.Center), close) { Icon(24.dp, Color(0xFF6C6C74), 1.7f, *Icons.close) }
            Round("Save the poster", Modifier.align(Alignment.CenterEnd), {
                if (busy) s.say("Still listening…")
                else if (!saving) { saving = true; scope.launch { s.keepPoster(x, words); saving = false } }
            }) { Icon(24.dp, Color(0xFF6C6C74).copy(alpha = if (busy || saving) .35f else 1f), 1.7f, *Icons.save) }
        }
    }
}
