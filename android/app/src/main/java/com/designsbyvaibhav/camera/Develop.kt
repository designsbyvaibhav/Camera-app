package com.designsbyvaibhav.camera

import java.util.SplittableRandom
import java.util.stream.IntStream
import kotlin.math.min
import kotlin.math.sqrt

// Turns a square camera picture into a Polaroid. The viewfinder does the same on the graphics chip,
// see Shaders.kt; a change here belongs there too.
//
// Photos are large, so this works on the pixels themselves and keeps only tiny copies next to them.

// the bright parts, very small: what will glow. 108 by 108, rgb, 0..1
private fun glowOf(px: IntArray, n: Int): FloatArray {
    val sum = FloatArray(27 * 27 * 3); val count = IntArray(27 * 27)
    for (y in 0 until n) { val row = y * 27 / n * 27
        for (x in 0 until n) { val c = px[y * n + x]; val i = row + x * 27 / n; count[i]++
            sum[i * 3] += (c shr 16 and 255) / 255f; sum[i * 3 + 1] += (c shr 8 and 255) / 255f; sum[i * 3 + 2] += (c and 255) / 255f } }
    for (i in sum.indices) { val v = sum[i] / count[i / 3]; sum[i] = v * v }
    val out = FloatArray(108 * 108 * 3); val o = FloatArray(3)
    for (y in 0 until 108) for (x in 0 until 108) { pick(sum, 27, (x + .5f) / 108, (y + .5f) / 108, o); o.copyInto(out, (y * 108 + x) * 3) }
    return out
}

// the colour at u, v (0..1) of a small n by n picture, blended between its pixels
private fun pick(s: FloatArray, n: Int, u: Float, v: Float, out: FloatArray) {
    val x = (u * n - .5f).coerceIn(0f, n - 1f); val y = (v * n - .5f).coerceIn(0f, n - 1f)
    val x0 = x.toInt(); val y0 = y.toInt(); val x1 = min(n - 1, x0 + 1); val y1 = min(n - 1, y0 + 1); val a = x - x0; val b = y - y0
    for (c in 0..2) out[c] = (s[(y0 * n + x0) * 3 + c] * (1 - a) + s[(y0 * n + x1) * 3 + c] * a) * (1 - b) + (s[(y1 * n + x0) * 3 + c] * (1 - a) + s[(y1 * n + x1) * 3 + c] * a) * b
}

// the colour that p becomes, blended between the steps of the table
private fun look(t: ByteArray, p: FloatArray, o: FloatArray) {
    val r = p[0].coerceIn(0f, 1f) * (STEPS - 1); val g = p[1].coerceIn(0f, 1f) * (STEPS - 1); val b = p[2].coerceIn(0f, 1f) * (STEPS - 1)
    val r0 = min(STEPS - 2, r.toInt()); val g0 = min(STEPS - 2, g.toInt()); val b0 = min(STEPS - 2, b.toInt())
    val x = r - r0; val y = g - g0; val z = b - b0; val at = ((b0 * STEPS + g0) * STEPS + r0) * 3
    val up = STEPS * 3; val deep = STEPS * up
    for (c in 0..2) {
        fun v(i: Int) = (t[at + i + c].toInt() and 255) / 255f
        fun flat(i: Int) = (v(i) * (1 - x) + v(i + 3) * x) * (1 - y) + (v(i + up) * (1 - x) + v(i + up + 3) * x) * y
        o[c] = flat(0) * (1 - z) + flat(deep) * z
    }
}

// px: n by n pixels, as ARGB. Changed in place.
fun develop(px: IntArray, n: Int, film: Film, seed: Long, grain: Float = film.grain, fine: Float = FINE) {
    val glow = glowOf(px, n); val r = SplittableRandom(seed)
    val g = GRAINS + 1; val noise = FloatArray(g * g) { (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5).toFloat() }
    val step = GRAINS.toFloat() / n
    IntStream.range(0, n).parallel().forEach { y ->
        val o = FloatArray(3); val p = FloatArray(3); val light = FloatArray(3); val dustOf = SplittableRandom(seed + y * 7919L)
        val v = y.toFloat() / n; val dy = v - .5f; val gy = y * step; val y0 = gy.toInt(); val b = gy - y0
        for (x in 0 until n) {
            val i = y * n + x; val c0 = px[i]; val u = x.toFloat() / n; val dx = u - .5f; val q = dx * dx + dy * dy
            // the lens: bright parts glow a little
            pick(glow, 108, u, v, light)
            for (c in 0..2) { val a = (c0 shr (16 - 8 * c) and 255) / 255f; p[c] = a + film.glow * light[c] * (1 - a) }
            // the film
            val dark = 1 - film.edge * (q * q * 4 + q * .5f); val l = p[0] * .3f + p[1] * .59f + p[2] * .11f
            val dust = ((dustOf.nextDouble() - .5) * fine / 255).toFloat()
            if (film.table != null) look(film.table, p, o) else for (c in 0..2) {
                val e = ((l + (p[c] - l) * film.sat) * dark + dust).coerceIn(0f, 1f)
                val s = e * (1 - film.curve) + e * e * (3 - 2 * e) * film.curve
                o[c] = (film.black[c] + (film.white[c] - film.black[c]) * s) / 255f
            }
            // grain shows most in the middle tones, like on film; with a table, in the bright ones
            val gx = x * step; val x0 = gx.toInt(); val a = gx - x0
            val z = (noise[y0 * g + x0] * (1 - a) + noise[y0 * g + x0 + 1] * a) * (1 - b) + (noise[(y0 + 1) * g + x0] * (1 - a) + noise[(y0 + 1) * g + x0 + 1] * a) * b
            val m = o[0] * .3f + o[1] * .59f + o[2] * .11f; val k = z * grain / 255 * (if (film.table != null) m else .45f + 2.2f * m * (1 - m))
            val far = min(1f, sqrt((u - .08f) * (u - .08f) + v * v) / .75f); val alpha = film.leakAlpha * (1 - far)
            var out = 255
            for (c in 0..2) {
                val leak = film.leak[c] / 255f; val w = (o[c] + k).coerceIn(0f, 1f)
                out = out shl 8 or ((w + (leak + (1 - leak) * far - w) * alpha) * 255 + .5f).toInt().coerceIn(0, 255)
            }
            px[i] = out
        }
    }
}
