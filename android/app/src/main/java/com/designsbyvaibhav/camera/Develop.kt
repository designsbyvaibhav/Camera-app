package com.designsbyvaibhav.camera

import java.util.SplittableRandom
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// Turns a square camera picture into a Polaroid. The viewfinder does the same on the graphics chip,
// see Shaders.kt; a change here belongs there too.

private class Plane(val n: Int, val d: FloatArray = FloatArray(n * n * 3)) // rgb, 0..1

private fun shrink(s: Plane, n: Int): Plane {
    val k = s.n.toFloat() / n
    // how much of every source pixel falls inside each new one
    val from = IntArray(n) { (it * k).toInt() }
    val part = Array(n) { i ->
        val a = i * k; val b = a + k; val last = min(s.n, kotlin.math.ceil(b - 1e-3f).toInt())
        FloatArray(last - from[i]) { j -> (min(b, from[i] + j + 1f) - max(a, (from[i] + j).toFloat())) / k }
    }
    val mid = FloatArray(n * s.n * 3)
    for (y in 0 until s.n) for (x in 0 until n) for (c in 0..2) {
        var v = 0f; val w = part[x]; var p = (y * s.n + from[x]) * 3 + c
        for (q in w) { v += s.d[p] * q; p += 3 }
        mid[(y * n + x) * 3 + c] = v
    }
    val o = Plane(n)
    for (y in 0 until n) { val w = part[y]; for (j in w.indices) { val q = w[j]; val row = (from[y] + j) * n * 3; val to = y * n * 3
        for (i in 0 until n * 3) o.d[to + i] += mid[row + i] * q } }
    return o
}

private fun grow(s: Plane, n: Int): Plane {
    val o = Plane(n); val k = s.n.toFloat() / n; val last = s.n - 1
    val a = IntArray(n); val b = IntArray(n); val f = FloatArray(n)
    for (i in 0 until n) { val p = ((i + .5f) * k - .5f).coerceIn(0f, last.toFloat()); a[i] = p.toInt(); b[i] = min(last, a[i] + 1); f[i] = p - a[i] }
    for (y in 0 until n) { val r0 = a[y] * s.n; val r1 = b[y] * s.n; val v = f[y]; var i = y * n * 3
        for (x in 0 until n) { val u = f[x]; val x0 = a[x]; val x1 = b[x]
            for (c in 0..2) {
                val t = s.d[(r0 + x0) * 3 + c] * (1 - u) + s.d[(r0 + x1) * 3 + c] * u
                val w = s.d[(r1 + x0) * 3 + c] * (1 - u) + s.d[(r1 + x1) * 3 + c] * u
                o.d[i++] = t * (1 - v) + w * v
            } } }
    return o
}

// px: n by n pixels, as ARGB. Changed in place.
fun develop(px: IntArray, n: Int, film: Film, seed: Long, grain: Float = GRAIN, fine: Float = FINE) {
    val p = Plane(n)
    for (i in px.indices) { val c = px[i]; p.d[i * 3] = (c shr 16 and 255) / 255f; p.d[i * 3 + 1] = (c shr 8 and 255) / 255f; p.d[i * 3 + 2] = (c and 255) / 255f }

    // the lens: soft, and bright parts glow
    val low = grow(shrink(p, DETAIL), n)
    for (i in p.d.indices) p.d[i] += (low.d[i] - p.d[i]) * SOFT
    val t = shrink(shrink(p, 108), 27)
    for (i in t.d.indices) t.d[i] *= t.d[i]
    val glow = grow(grow(t, 108), n)
    for (i in p.d.indices) p.d[i] += GLOW * glow.d[i] * (1 - p.d[i])

    // the film
    val r = SplittableRandom(seed)
    val g = GRAINS + 1; val noise = FloatArray(g * g) { (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5).toFloat() }
    val step = GRAINS.toFloat() / n; val o = FloatArray(3)
    for (y in 0 until n) for (x in 0 until n) {
        val i = y * n + x; val u = x.toFloat() / n; val v = y.toFloat() / n
        val dx = u - .5f; val dy = v - .5f; val q = dx * dx + dy * dy
        val dark = 1 - film.edge * (q * q * 4 + q * .5f)
        val R = p.d[i * 3]; val G = p.d[i * 3 + 1]; val B = p.d[i * 3 + 2]; val l = R * .3f + G * .59f + B * .11f
        val dust = ((r.nextDouble() - .5) * fine / 255).toFloat()
        for (c in 0..2) {
            val e = ((l + (p.d[i * 3 + c] - l) * film.sat) * dark + dust).coerceIn(0f, 1f)
            val s = e * (1 - S_CURVE) + e * e * (3 - 2 * e) * S_CURVE
            o[c] = (film.black[c] + (film.white[c] - film.black[c]) * s) / 255f
        }
        // grain shows most in the middle tones, like on film
        val gx = x * step; val gy = y * step; val x0 = gx.toInt(); val y0 = gy.toInt(); val a = gx - x0; val b = gy - y0
        val z = (noise[y0 * g + x0] * (1 - a) + noise[y0 * g + x0 + 1] * a) * (1 - b) + (noise[(y0 + 1) * g + x0] * (1 - a) + noise[(y0 + 1) * g + x0 + 1] * a) * b
        val m = o[0] * .3f + o[1] * .59f + o[2] * .11f; val k = z * grain / 255 * (.45f + 2.2f * m * (1 - m))
        val far = min(1f, sqrt((u - .08f) * (u - .08f) + v * v) / .75f); val alpha = film.leakAlpha * (1 - far)
        var out = 255
        for (c in 0..2) {
            val leak = film.leak[c] / 255f; val w = (o[c] + k).coerceIn(0f, 1f)
            out = out shl 8 or ((w + (leak + (1 - leak) * far - w) * alpha) * 255 + .5f).toInt().coerceIn(0, 255)
        }
        px[i] = out
    }
}
