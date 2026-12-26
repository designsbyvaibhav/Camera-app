package com.designsbyvaibhav.camera

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// The soft white material everything is made of. Sizes and blurs are written as in styles.css.

val NUM = FontFamily(Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold))
val QUIET = FontFamily(Font(R.font.instrument, FontWeight.Medium), Font(R.font.instrument_semibold, FontWeight.SemiBold))
val TEXT = FontFamily(Font(R.font.inter))
val HAND = FontFamily(Font(R.font.handwriting))

private fun blurred(colour: Color, px: Float, style: Brush? = null, size: Size = Size.Zero) = Paint().apply {
    if (style != null) style.applyTo(size, this, 1f) else color = colour
    // css blurs by half the number it's given; Android's radius counts differently
    val r = (px / 2 - .5f) / .57735f
    if (r > 0) asFrameworkPaint().maskFilter = BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL)
}
private fun path(r: Rect, corner: Float) = Path().apply { val c = CornerRadius(max(0f, corner)); addRoundRect(RoundRect(r, c)) }

fun DrawScope.shadow(x: Float, y: Float, blur: Float, spread: Float, colour: Color, corner: Float, at: Rect = Rect(Offset.Zero, size)) {
    val s = spread.dp.toPx(); val r = at.inflate(s).translate(x.dp.toPx(), y.dp.toPx())
    if (r.width > 0) drawIntoCanvas { it.drawPath(path(r, corner + s), blurred(colour, blur.dp.toPx())) }
}
// a shadow on the inside, as if the shape is a hole
fun DrawScope.inner(x: Float, y: Float, blur: Float, colour: Color, corner: Float, at: Rect = Rect(Offset.Zero, size)) {
    val far = (blur * 3 + abs(x) + abs(y)).dp.toPx()
    val ring = Path().apply {
        fillType = PathFillType.EvenOdd; addRect(at.inflate(far))
        addRoundRect(RoundRect(at.translate(x.dp.toPx(), y.dp.toPx()), CornerRadius(corner)))
    }
    clipPath(path(at, corner)) { drawIntoCanvas { it.drawPath(ring, blurred(colour, blur.dp.toPx())) } }
}
fun slanted(degrees: Float, size: Size, vararg stops: Pair<Float, Color>): Brush {
    val a = Math.toRadians(degrees.toDouble()); val dx = sin(a).toFloat(); val dy = -cos(a).toFloat()
    val half = (abs(size.width * dx) + abs(size.height * dy)) / 2; val c = Offset(size.width / 2, size.height / 2); val d = Offset(dx * half, dy * half)
    return Brush.linearGradient(*stops, start = c - d, end = c + d)
}
private fun DrawScope.dip(inset: Float, blur: Float, corner: Float, brush: Brush, alpha: Float = 1f, at: Rect = Rect(Offset.Zero, size), shades: DrawScope.(Rect, Float) -> Unit) {
    val r = at.deflate(inset.dp.toPx()); val c = corner - inset.dp.toPx() * .5f
    drawIntoCanvas { val p = blurred(Color.Black, blur.dp.toPx() * 2, brush, size); p.alpha = alpha; it.drawPath(path(r, c), p) }
    shades(r, c)
}

fun DrawScope.body() = drawRect(slanted(155f, size, 0f to Color(0xFFF6F6F8), .62f to Color(0xFFECECF0), 1f to Color(0xFFDFE0E6)))

private fun DrawScope.shallow(corner: Float) =
    dip(2f, 1.4f, corner, slanted(140f, size, 0f to Color(0xFFDADCE4), .45f to Color(0xFFE8E9EE), 1f to Color(0xFFF5F5F8))) { r, c ->
        inner(3f, 4f, 8f, Color(0x389EA2B1), c, r); inner(-3f, -4f, 7f, Color(0xB3FFFFFF), c, r)
    }

// the shutter: the body swells up around it, then dips in like a thumbprint in clay
fun DrawScope.shutter(pressed: Float) {
    val c = size.width / 2
    shadow(5f, 7f, 11f, 0f, Color(0x7AA3A7B6), c); shadow(13f, 17f, 28f, 1f, Color(0xA69A9EAE), c); shadow(-9f, -11f, 22f, 3f, Color.White, c)
    drawCircle(CLAY)
    dip(3f, 1.6f, c, slanted(140f, size, .06f to Color(0xFFAEB2C0), .36f to Color(0xFFCDD0D9), .62f to Color(0xFFE9EAEF), .9f to Color(0xFFFDFDFF))) { r, k ->
        inner(-6f, -8f, 12f, Color.White, k, r); inner(5f, 7f, 12f, Color(0x668F94A5), k, r)
    }
    if (pressed > 0) dip(3f, 1.6f, c, slanted(140f, size, .04f to Color(0xFF9398A9), .4f to Color(0xFFB9BDC9), .7f to Color(0xFFD9DBE2), .94f to Color(0xFFF0F1F5)), pressed) { r, k ->
        inner(-4f, -5f, 9f, Color.White.copy(alpha = .69f * pressed), k, r); inner(8f, 11f, 18f, Color(0xFF7B8094).copy(alpha = .65f * pressed), k, r)
    }
}

// The red recording button. All its shades run straight down, so it looks the same along its whole
// length. It is painted once, at its widest, and any shorter one is made of its two ends: painting soft
// shadows anew for every step of the animation is too slow to look smooth.
class Red(val picture: ImageBitmap, val wide: Float, val tall: Float, val room: Float)
fun Density.red(wide: Float, tall: Float): Red {
    val room = ceil(52.dp.toPx()); val whole = Size(ceil(wide + 2 * room), ceil(tall + 2 * room)); val b = ImageBitmap(whole.width.toInt(), whole.height.toInt())
    CanvasDrawScope().draw(this, LayoutDirection.Ltr, Canvas(b), whole) {
        val at = Rect(Offset(room, room), Size(wide, tall)); val c = tall / 2
        shadow(5f, 7f, 11f, 0f, Color(0x7AA3A7B6), c, at); shadow(13f, 17f, 28f, 1f, Color(0xA69A9EAE), c, at); shadow(-9f, -11f, 22f, 3f, Color.White, c, at)
        drawPath(path(at, c), CLAY)
        dip(3f, 1.6f, c, Brush.verticalGradient(listOf(Color(0xFFBC2A21), HOT, Color(0xFFE2453A)), at.top, at.bottom), at = at) { r, k ->
            inner(0f, 6f, 12f, Color(0x807A120C), k, r); inner(0f, -4f, 8f, Color(0x73FF9A8E), k, r)
        }
    }
    return Red(b, wide, tall, room)
}
fun DrawScope.red(r: Red, middle: Offset, wide: Float, tall: Float, alpha: Float) {
    val k = tall / r.tall; val half = wide / k / 2; val y = -r.tall / 2 - r.room; val far = r.wide + 2 * r.room
    withTransform({ translate(middle.x, middle.y); scale(k, k, Offset.Zero) }) {
        clipRect(-far, -far, 0f, far) { drawImage(r.picture, Offset(-half - r.room, y), alpha) }
        clipRect(0f, -far, far, far) { drawImage(r.picture, Offset(half - r.wide - r.room, y), alpha) }
    }
}
// White wave lines, one per level, travelling to the left. step: how far the newest one has come in, 0 to 1
fun DrawScope.waves(levels: List<Float>, from: Float, to: Float, step: Float, alpha: Float) {
    val w = 3.dp.toPx(); val gap = 7.dp.toPx(); val mid = size.height / 2; val tall = 56.dp.toPx().coerceAtMost(size.height * .5f); val fade = 26.dp.toPx()
    var i = 0; var x = to + gap * (1 - step)
    while (x > from) {
        val h = w + (tall - w) * (levels.getOrNull(levels.size - 1 - i) ?: 0f); val a = (min(x - from, (to - x) * 2) / fade).coerceIn(0f, 1f) * alpha
        if (a > 0) drawLine(Color.White.copy(alpha = a), Offset(x, mid - (h - w) / 2), Offset(x, mid + (h - w) / 2 + .01f), w, StrokeCap.Round)
        i++; x -= gap
    }
}
// gallery and zoom on the camera
fun DrawScope.key(corner: Float) {
    shadow(6f, 8f, 15f, 0f, Color(0x4D9A9EAE), corner); shadow(-5f, -6f, 13f, 1f, Color(0xD9FFFFFF), corner)
    drawPath(path(Rect(Offset.Zero, size), corner), CLAY); shallow(corner)
}
// A line as the pen of the handwriting draws it: thin going up, heavier coming down, fading at both ends.
// line: a single stroke. weight: how thick it is on average, in pixels
fun ink(line: Path, weight: Float): Path {
    val m = PathMeasure().apply { setPath(line, false) }; val long = m.length; val n = max(2, (long / 1.5f).toInt())
    val one = ArrayList<Offset>(n + 1); val other = ArrayList<Offset>(n + 1); var press = -1f
    for (i in 0..n) {
        val d = long * i / n; val p = m.getPosition(d); val t = m.getTangent(d); if (p == Offset.Unspecified || t == Offset.Unspecified) continue
        val now = .7f + .75f * (t.y * .5f + .5f); press = if (press < 0) now else press + (now - press) * .12f
        val w = weight / 2 * press * (.3f + .7f * min(1f, min(d, long - d) / (weight * 5)))
        one.add(Offset(p.x - t.y * w, p.y + t.x * w)); other.add(Offset(p.x + t.y * w, p.y - t.x * w))
    }
    return Path().apply { (one + other.asReversed()).forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
}
// The keys of the player, on a 24 by 24 grid, leaning like the letters. Corners overshoot, as they do in a quick hand.
val PLAY = listOf("M7.5 3.5C11 6.2 15 8.8 19.5 11.3C14.5 14.3 9.5 17.3 4 20.5")
val PAUSE = listOf("M9.5 4C8.5 9.3 7.2 14.7 5.5 20.3", "M18 3.5C17 8.8 15.7 14.2 14 19.8")

// the card of a Polaroid: thin, so its shadow stays close
fun DrawScope.paper(corner: Float, card: Size = size) {
    val at = Rect(Offset.Zero, card); shadow(0f, 10f, 20f, -8f, Color(0x332A2A3A), corner, at); shadow(0f, 1.5f, 3.5f, 0f, Color(0x472A2A3A), corner, at)
    drawRoundRect(PAPER, size = card, cornerRadius = CornerRadius(corner))
}
// the keys that float over the photos
fun DrawScope.floating(corner: Float) {
    shadow(0f, 12f, 22f, -2f, Color(0x664A4D5A), corner); shadow(0f, 1f, 2f, 0f, Color(0x404A4D5A), corner)
    drawPath(path(Rect(Offset.Zero, size), corner), CLAY); shallow(corner)
    drawPath(path(Rect(Offset.Zero, size).deflate(.5.dp.toPx()), corner), Color.White, style = Stroke(1.dp.toPx()))
}
fun DrawScope.pressed(p: Float, corner: Float) {
    if (p <= 0) return
    drawPath(path(Rect(Offset.Zero, size), corner), Color(0xFFA9ADBC).copy(alpha = .2f * p))
    inner(4f, 5f, 10f, Color(0xFF868B9C).copy(alpha = .4f * p), corner); inner(-2f, -3f, 6f, Color.White.copy(alpha = .5f * p), corner)
}

// a drawn icon on a 24 by 24 grid, the same paths as the web version
@Composable fun Icon(size: Dp, colour: Color, width: Float, vararg paths: String, modifier: Modifier = Modifier) {
    val drawn = androidx.compose.runtime.remember(*paths) { paths.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier.size(size)) { scale(this.size.width / 24, Offset.Zero) { for (p in drawn) drawPath(p, colour, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
}
private fun circle(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"
object Icons {
    val gallery = arrayOf("M9 3.5h9.5a2 2 0 0 1 2 2v9.5a2 2 0 0 1-2 2h-9.5a2 2 0 0 1-2-2v-9.5a2 2 0 0 1 2-2z", "M16.5 20.5H5.5a2 2 0 0 1-2-2v-11M7.5 14.5l4-4 3.2 3.2 1.8-1.7 3.5 3.3", circle(16.3f, 7.8f, 1f))
    val plus = arrayOf("M12 5v14M5 12h14"); val minus = arrayOf("M5 12h14")
    val camera = arrayOf("M3 8h4l2-3h6l2 3h4v11H3z", circle(12f, 13f, 3.6f))
    val time = arrayOf("M5 3v18", "M9.7 3.44l7.96-.84.73 6.96-7.96.84z", "M11.88 13.6l7.96.84-.73 6.96-7.96-.84z")
    val cards = arrayOf("M5 4h14a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-14a1.5 1.5 0 0 1-1.5-1.5v-4a1.5 1.5 0 0 1 1.5-1.5z", "M5 14h14a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-14a1.5 1.5 0 0 1-1.5-1.5v-4a1.5 1.5 0 0 1 1.5-1.5z", "M9 4v7M9 14v7")
    val voice = arrayOf("M4 10.5v3M8 7.5v9M12 4.5v15M16 8.5v7M20 10.5v3")
    val play = arrayOf("M8.5 5.5v13l10.5-6.5z"); val pause = arrayOf("M8.8 6v12", "M15.2 6v12")
    val close = arrayOf("M6 6l12 12M18 6L6 18")
    val save = arrayOf("M12 4v11M7.5 10.8l4.5 4.5 4.5-4.5M4.5 16.5v2a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-2")
}
