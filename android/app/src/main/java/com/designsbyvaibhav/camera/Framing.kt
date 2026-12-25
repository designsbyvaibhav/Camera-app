package com.designsbyvaibhav.camera

import kotlin.math.min

class Box(val x: Float, val y: Float, val w: Float, val h: Float)

// The photo square inside a viewfinder of W by H: the bright part, and exactly what is saved.
fun square(W: Float, H: Float): Box { val n = min(W, H); return Box((W - n) / 2, (H - n) * SQUARE_AT, n, n) }

// Which part of an upright camera picture of w by h fills the viewfinder. zoom: only what the camera
// can't do itself.
fun seen(w: Float, h: Float, W: Float, H: Float, zoom: Float): Box {
    val k = min(w / W, h / H) / zoom
    return Box((w - W * k) / 2, (h - H * k) / 2, W * k, H * k)
}

fun shot(w: Float, h: Float, W: Float, H: Float, zoom: Float): Box {
    val f = seen(w, h, W, H, zoom); val s = square(W, H); val k = f.w / W
    return Box(f.x + s.x * k, f.y + s.y * k, s.w * k, s.h * k)
}
