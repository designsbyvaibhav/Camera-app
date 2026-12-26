package com.designsbyvaibhav.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.max

// A message, written by hand at the top of the screen, as if someone writes it there for you.
// For every dot of ink it is worked out when the pen gets there: the ink runs along the letters, one after the other.
class Written(words: String, face: Typeface, colour: Int, size: Float, wide: Int, thick: Float) {
    val w = wide.coerceAtLeast(1); val h: Int; val takes: Float // in ms
    private val ink: IntArray; private val at: FloatArray // when each dot is written, in ms; -1 where there is no ink
    private val out: IntArray; private val pages: List<Bitmap>; private var turn = 0

    init {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; color = colour; textSize = size; style = Paint.Style.FILL_AND_STROKE; strokeWidth = thick }
        val l = StaticLayout.Builder.obtain(words, 0, words.length, p, w).setAlignment(Layout.Alignment.ALIGN_CENTER).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build()
        val edge = (size * .3f).toInt(); h = l.height + 2 * edge
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas(b).apply { translate(0f, edge.toFloat()); l.draw(this) }
        ink = IntArray(w * h); b.getPixels(ink, 0, w, 0, 0, w, h); out = IntArray(w * h); pages = listOf(b, Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888))
        at = FloatArray(w * h) { -1f }
        fun line(y: Int) = l.getLineForVertical(y - edge)

        // the separate strokes: pieces of ink that hang together
        class Stroke(val dots: IntArray, val line: Int, val left: Int, val right: Int)
        val seen = BooleanArray(w * h); val queue = IntArray(w * h); val strokes = ArrayList<Stroke>()
        fun spread(from: Int, fresh: (Int, Int) -> Boolean): Int { // visits everything connected to a dot, nearest first
            var head = 0; var tail = 0; queue[tail++] = from
            while (head < tail) {
                val i = queue[head++]; val x = i % w; val y = i / w
                for (dy in -1..1) for (dx in -1..1) { val nx = x + dx; val ny = y + dy; if (nx in 0 until w && ny in 0 until h) { val n = ny * w + nx; if (ink[n] != 0 && fresh(n, i)) queue[tail++] = n } }
            }
            return tail
        }
        for (i in ink.indices) if (ink[i] != 0 && !seen[i]) {
            seen[i] = true; val n = spread(i) { d, _ -> if (seen[d]) false else { seen[d] = true; true } }
            val dots = queue.copyOf(n); strokes.add(Stroke(dots, line(dots.sumOf { it / w.toLong() }.div(n).toInt()), dots.minOf { it % w }, dots.maxOf { it % w }))
        }
        strokes.sortWith(compareBy({ it.line }, { it.left + it.right }))

        // along each one, starting where a pen would: at the top left. Then on to the next, sooner if it is near
        var now = 0f; var pen = -1; var row = 0
        for (s in strokes) {
            if (pen >= 0) now += if (s.line != row) size * 1.6f else size * .12f + max(0, s.left - pen) * .9f
            val from = s.dots.minBy { (it % w) * 1f + (it / w) * .6f }; at[from] = now
            var last = now; spread(from) { d, near -> if (at[d] >= 0) false else { at[d] = at[near] + 1; last = max(last, at[d]); true } }
            now = last; pen = s.right; row = s.line
        }
        // at an even speed, but nobody waits long for a message
        val k = (words.length * 62f).coerceIn(500f, 1900f) / max(1f, now)
        for (i in at.indices) if (at[i] >= 0) at[i] *= k
        takes = now * k + WET
    }

    // what is on the screen after this many ms
    fun page(ms: Float): Bitmap {
        for (i in ink.indices) { val t = at[i]; out[i] = if (t < 0) 0 else { val a = ((ms - t) / WET).coerceIn(0f, 1f); val c = ink[i]; ((c ushr 24) * a).toInt() shl 24 or (c and 0xFFFFFF) } }
        turn = 1 - turn; return pages[turn].also { it.setPixels(out, 0, w, 0, 0, w, h) } // never the one that is being shown
    }
    private companion object { const val WET = 45f }
}

@Composable
fun Note(s: State, modifier: Modifier) {
    val c = LocalContext.current; val d = LocalDensity.current; val face = remember { c.resources.getFont(R.font.handwriting) }
    // it belongs to the screen it was written on; one that stays is always about the camera
    var words by remember { mutableStateOf("") }; var light by remember { mutableStateOf(false) }; var glad by remember { mutableStateOf(false) }
    remember(s.said) { s.message?.let { words = it; light = s.gallery && !s.stays; glad = s.glad } }
    val on = s.message != null && light == s.gallery; val a by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 0 else 300))
    if (words.isEmpty() || !on && a <= 0f) return
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        val wide = constraints.maxWidth
        val w = remember(s.said, wide, d) { with(d) { Written(words, face, (if (light) (if (glad) PEN else RED) else if (glad) PEN_LIT else RED_LIT).toArgb(), 16.sp.toPx(), wide, .35f.dp.toPx()) } }
        val ms = remember(w) { Animatable(if (s.still) w.takes else 0f) }
        LaunchedEffect(w) { ms.animateTo(w.takes, tween(((w.takes - ms.value).toInt()), easing = LinearEasing)); if (!s.stays) { delay(NOTE_SHOWS); s.hush() } }
        val page by remember(w) { derivedStateOf { w.page(ms.value).asImageBitmap() } }
        Spacer(Modifier.size(with(d) { w.w.toDp() }, with(d) { w.h.toDp() }).graphicsLayer { alpha = a; rotationZ = -1.5f }.drawBehind { drawImage(page) }.semantics { text = AnnotatedString(words); liveRegion = LiveRegionMode.Polite })
    }
}
