package com.designsbyvaibhav.camera

import android.view.TextureView
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

@Composable
fun CameraScreen(s: State, finder: Finder?, feel: Feel?, zoomTo: (Float) -> Unit, shoot: (Size, Boolean) -> Boolean, endVoice: () -> Unit, open: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }; var shown by remember { mutableStateOf(false) }; var labels by remember { mutableIntStateOf(0) }
    fun label(t: String) { name = t; shown = true; labels++ }
    LaunchedEffect(labels) { if (labels > 0) { delay(NAME_SHOWS); shown = false } }
    LaunchedEffect(s.live) { if (s.live) label(FILMS[s.film].name) }

    var glass by remember { mutableStateOf(Rect.Zero) }; var gallery by remember { mutableStateOf(Rect.Zero) }
    val blink = remember { Animatable(0f) }; val fly = remember { Animatable(1f) }; val nudge = remember { Animatable(1f) }

    fun away() {
        if (!s.still) scope.launch { fly.snapTo(0f); fly.animateTo(1f, tween(560, 110, LinearEasing)) }
        scope.launch { delay(400); nudge.animateTo(1f, keyframes { durationMillis = 450; .94f at 157 }) }
    }
    var owed by remember { mutableStateOf(false) }
    LaunchedEffect(s.recording) { if (!s.recording && owed) { owed = false; delay(180); away() } }
    fun press(voice: Boolean = false): Boolean {
        if (!shoot(glass.size, voice)) return false
        scope.launch { blink.snapTo(1f); blink.animateTo(0f, keyframes { durationMillis = 260; 1f at 143 using LinearEasing }) }
        if (s.recording) owed = true else away() // with a voice, the print leaves when the voice is finished
        return true
    }

    val view = LocalView.current
    LaunchedEffect(s.recording) {
        view.keepScreenOn = s.recording
        if (s.recording) { s.seconds = 0; s.levels.clear(); while (s.seconds < VOICE_MOST) { delay(1000); s.seconds++ }; endVoice() }
    }

    /* films: the next one wipes in under the finger */
    val drag = remember { Animatable(0f) }
    fun other(d: Float) = s.film + if (d < 0) 1 else -1
    fun wipe(d: Float) {
        val k = other(d); val f = finder ?: return
        f.film = s.film
        if (d == 0f || k !in FILMS.indices) { f.from = 0f; f.to = 0f } else {
            val p = (abs(d) / glass.width.coerceAtLeast(1f)).coerceAtMost(1f); f.next = k
            if (d < 0) { f.from = 1 - p; f.to = 1f } else { f.from = 0f; f.to = p }
        }
        f.redraw()
    }
    fun use(k: Int) { s.film = k; wipe(0f) }

    // the shutter stretches into a red button while it records, and the keys next to it make room
    val stretch = animateFloatAsState(if (s.recording) 1f else 0f, if (s.still) snap() else tween(if (s.recording) VOICE_OPEN else VOICE_CLOSE, easing = CubicBezierEasing(.45f, 0f, .2f, 1f)))
    val opened = { stretch.value.coerceIn(0f, 1f) } // read only while drawing, so the screen isn't built anew for every step
    fun GraphicsLayerScope.aside(way: Int) {
        val o = opened()
        compositingStrategy = CompositingStrategy.ModulateAlpha // keeps the soft shadows whole
        translationX = way * 40.dp.toPx() * o; alpha = 1 - (o * 1.6f).coerceAtMost(1f)
    }

    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { body() }) {
        val inset = WindowInsets.safeDrawing.asPaddingValues(); val top = inset.calculateTopPadding(); val bottom = inset.calculateBottomPadding()
        val key = min(104f, min(maxHeight.value * .145f, maxWidth.value * .27f)).dp; val panel = min(176f, maxHeight.value * .245f).dp
        val corner = key * .2f; val room = maxWidth - 18.dp
        Column(Modifier.fillMaxSize().padding(start = 9.dp, end = 9.dp, top = 9.dp + top)) {
            Box(Modifier.weight(1f).fillMaxWidth().drawBehind {
                val c = 38.dp.toPx()
                fun ring(w: Float, colour: Color) = drawRoundRect(colour, Offset(-w.dp.toPx(), -w.dp.toPx()), Size(size.width + 2 * w.dp.toPx(), size.height + 2 * w.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(c + w.dp.toPx()))
                ring(3.5f, Color(0xFFDADADD)); ring(2.5f, Color.White); ring(1f, Color(0xFFC3C3C7))
                drawRoundRect(slanted(160f, size, 0f to Color(0xFF1B1B1D), .22f to Color(0xFF050506), 1f to Color.Black), cornerRadius = androidx.compose.ui.geometry.CornerRadius(c))
            }.padding(13.dp)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(25.dp)).drawBehind { drawRect(Color(0xFF1B1B1F)) }
                    .onGloballyPositioned { glass = it.boundsInRoot() }
                    .semantics {
                        contentDescription = "Camera. Film: ${FILMS[s.film].name}"
                        customActions = listOfNotNull(
                            FILMS.getOrNull(s.film + 1)?.let { CustomAccessibilityAction("Change film to ${it.name}") { use(s.film + 1); true } },
                            FILMS.getOrNull(s.film - 1)?.let { CustomAccessibilityAction("Change film to ${it.name}") { use(s.film - 1); true } })
                    }
                    .pointerInput(finder) {
                        awaitEachGesture {
                            val down = awaitFirstDown(); if (!s.live || s.recording || drag.isRunning) return@awaitEachGesture
                            var d = 0f
                            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, over -> c.consume(); d = over } ?: return@awaitEachGesture
                            val x0 = start.position.x - d
                            fun move(x: Float) { d = x - x0; wipe(d); FILMS.getOrNull(other(d))?.let { label(it.name) } }
                            val ok = horizontalDrag(start.id) { move(it.position.x); it.consume() }
                            val k = other(d); if (k !in FILMS.indices || d == 0f) { wipe(0f); return@awaitEachGesture }
                            val go = ok && abs(d) > SWIPE_CONFIRM.dp.toPx(); val old = s.film
                            if (go) feel?.buzz(8)
                            label(FILMS[if (go) k else old].name)
                            scope.launch {
                                drag.snapTo(d)
                                drag.animateTo(if (go) sign(d) * size.width else sign(d) * .01f, tween(SWIPE_SETTLE, easing = LinearOutSlowInEasing)) { wipe(value) }
                                use(if (go) k else old)
                            }
                        }
                    }) {
                    if (finder != null) AndroidView({ TextureView(it).apply { surfaceTextureListener = finder } }, Modifier.fillMaxSize())
                    Spacer(Modifier.fillMaxSize().drawBehind {
                        if (s.live) {
                            val q = square(size.width, size.height); val end = q.y + q.h; val right = q.x + q.w
                            drawRect(DIM, size = Size(size.width, q.y)); drawRect(DIM, Offset(0f, end), Size(size.width, size.height - end))
                            drawRect(DIM, Offset(0f, q.y), Size(q.x, q.h)); drawRect(DIM, Offset(right, q.y), Size(size.width - right, q.h))
                        }
                        if (blink.value > 0) drawRect(Color.Black, alpha = blink.value)
                    })
                    val a by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 120 else 450))
                    BasicText(name, Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp).graphicsLayer { alpha = if (s.recording) 0f else a }.clearAndSetSemantics {},
                        style = TextStyle(Color.White, 24.sp, FontWeight.SemiBold, fontFamily = NUM, shadow = Shadow(Color(0xBB000000), Offset(0f, 2f), 16f)))
                }
            }
            Box(Modifier.fillMaxWidth().height(panel + bottom)) {
                Row(Modifier.fillMaxSize().padding(top = 5.dp, bottom = 1.dp + bottom), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).graphicsLayer { aside(-1) }, Alignment.Center) {
                        val n = s.shots.size
                        Pressable("Open the gallery" + if (n > 0) ", $n photo${if (n == 1) "" else "s"}" else "", Modifier.size(key).onGloballyPositioned { gallery = it.boundsInRoot() }.graphicsLayer { scaleX = nudge.value; scaleY = nudge.value },
                            { key(corner.toPx()); pressed(it, corner.toPx()) }, { if (!s.recording) open() }) { Icon(32.dp, Color(0xFF74747C), 1.5f, *Icons.gallery) }
                    }
                    Shutter(s, Modifier.zIndex(1f).size(key), opened, room, ::press, endVoice)
                    Box(Modifier.weight(1f).graphicsLayer { aside(1) }, Alignment.Center) { Zoom(key, corner, s, feel, ::label, zoomTo) }
                }
                Hint(opened, Modifier.align(Alignment.TopCenter).height((panel - key) / 2 + 2.dp))
            }
        }
        Fly(fly.value, glass, gallery)
    }
}

// What holding the shutter does. While it records, the words roll over to "Recording"
@Composable
private fun Hint(open: () -> Float, modifier: Modifier) {
    val size = with(LocalDensity.current) { HINT_SIZE.dp.toSp() } // there is only room for one size
    Box(modifier.fillMaxWidth().clearAndSetSemantics {}, Alignment.Center) {
        @Composable fun words(t: String, colour: Color, weight: FontWeight, shown: () -> Float, down: () -> Dp) =
            BasicText(t, Modifier.offset { IntOffset(0, down().roundToPx()) }, style = TextStyle(colour, size, weight, fontFamily = TEXT), color = { colour.copy(alpha = shown().coerceIn(0f, 1f)) })
        words(HINT, MUTE, FontWeight.Medium, { 1 - open() * 2 }, { (-10).dp * open() }); words("Recording", HOT, FontWeight.SemiBold, { open() * 2 - 1 }, { 10.dp * (1 - open()) })
    }
}

// something soft that can be pressed; draw gets how far it is pressed in
@Composable
fun Pressable(what: String, modifier: Modifier, draw: androidx.compose.ui.graphics.drawscope.DrawScope.(Float) -> Unit, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val touch = remember { MutableInteractionSource() }; val down by touch.collectIsPressedAsState()
    val p by animateFloatAsState(if (down) 1f else 0f, tween(if (down) 50 else 200))
    Box(modifier.drawBehind { draw(p) }.clickable(touch, null, role = Role.Button, onClick = onClick).semantics { contentDescription = what }, Alignment.Center, content = content)
}

// A tap takes a photo. Held down, it takes the photo and then records until it is let go.
@Composable
private fun Shutter(s: State, modifier: Modifier, open: () -> Float, room: Dp, press: (Boolean) -> Boolean, endVoice: () -> Unit) {
    var down by remember { mutableStateOf(false) }; val p by animateFloatAsState(if (down) 1f else 0f, tween(if (down) 50 else 200))
    val take by rememberUpdatedState(press); val end by rememberUpdatedState(endVoice)
    // how far the newest wave line has come in, so that the waves glide instead of jump
    var step by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(s.recording) {
        var beat = s.beats; var from = 0L; var long = VOICE_BEAT * 1e6f
        while (s.recording && !s.still) withFrameNanos { t ->
            if (s.beats != beat) { if (from > 0) long = (t - from).toFloat().coerceIn(4e7f, 12e7f); beat = s.beats; from = t }
            step = ((t - from) / long).coerceIn(0f, 1f)
        }
        step = 1f
    }
    val ink = rememberTextMeasurer(); val size = with(LocalDensity.current) { 24.dp.toSp() }
    Box(modifier
        .semantics { contentDescription = "Take a photo. Hold to add your voice"; role = Role.Button; onClick { take(false) } }
        .pointerInput(Unit) { awaitEachGesture {
            awaitFirstDown(); down = true; var voice = false
            try {
                var tap = false
                val over = withTimeoutOrNull(VOICE_HOLD) { tap = waitForUpOrCancellation() != null; true }
                if (tap) take(false)
                else if (over == null) { voice = take(true); do { val e = awaitPointerEvent() } while (e.changes.any { it.pressed }) }
            } finally { down = false; if (voice) end() }
        } }) {
        Spacer(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = if (open() < .1f) 1f else 0f }.drawBehind { shutter(p) })
        // the red button grows out of the shutter
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val h = this.size.height; val low = h * .8f; val wide = room.toPx() - 12.dp.toPx(); val red = red(wide, low)
            onDrawBehind {
                val o = open()
                if (o > 0) {
                    // first it turns red, then it grows to both sides, then the waves and the time come up
                    val g = ((o - .1f) / .9f).coerceAtLeast(0f); val w = h + (wide - h) * g; val left = center.x - w / 2; val right = center.x + w / 2; val a = ((o - .68f) / .3f).coerceIn(0f, 1f)
                    red(red, Offset(center.x.roundToInt().toFloat(), center.y), w, h + (low - h) * g, (o * 10).coerceAtMost(1f))
                    if (a > 0) {
                        val t = ink.measure("%d:%02d".format(s.seconds / 60, s.seconds % 60), TextStyle(Color.White, size, FontWeight.SemiBold, fontFamily = NUM, fontFeatureSettings = "tnum"))
                        val x = right - 28.dp.toPx() - t.size.width; drawText(t, Color.White, Offset(x, center.y - t.size.height / 2f), a)
                        waves(s.levels, left + 20.dp.toPx(), x - 14.dp.toPx(), step, a)
                    }
                }
            }
        })
    }
}

@Composable
private fun Zoom(key: Dp, corner: Dp, s: State, feel: Feel?, label: (String) -> Unit, zoomTo: (Float) -> Unit) {
    var level by remember { mutableIntStateOf(0) }; val glide = remember { Animatable(1f) }; val scope = rememberCoroutineScope()
    fun by(d: Int) {
        if (!s.live || s.recording) return
        val to = (level + d).coerceIn(ZOOMS.indices); if (to != level) feel?.buzz(6)
        level = to; label(ZOOMS[to].toString().removeSuffix(".0") + "×")
        scope.launch { glide.animateTo(ZOOMS[to], tween(ZOOM_GLIDE)) { zoomTo(value) } }
    }
    Column(Modifier.size(key).drawBehind {
        key(corner.toPx())
        val x = size.width * .18f; val h = 2.dp.toPx()
        drawRect(Brush.verticalGradient(listOf(Color(0xFFC3C6D1), Color.White), size.height / 2 - h / 2, size.height / 2 + h / 2), Offset(x, size.height / 2 - h / 2), Size(size.width - 2 * x, h))
    }) {
        for ((d, what) in listOf(1 to "Zoom in", -1 to "Zoom out")) {
            var down by remember { mutableStateOf(false) }; val p by animateFloatAsState(if (down) 1f else 0f, tween(if (down) 50 else 200))
            val end = level == if (d > 0) ZOOMS.lastIndex else 0
            Box(Modifier.weight(1f).fillMaxWidth().clip(if (d > 0) RoundedCornerShape(corner, corner, 6.dp, 6.dp) else RoundedCornerShape(6.dp, 6.dp, corner, corner))
                .drawBehind { pressed(p, 6.dp.toPx()) }
                .semantics { contentDescription = what; role = Role.Button; if (end) disabled(); onClick { by(d); true } }
                .pointerInput(d) { awaitEachGesture {
                    awaitFirstDown(); down = true; by(d)
                    val hold = scope.launch { while (true) { delay(ZOOM_REPEAT); by(d) } }
                    try { do { val e = awaitPointerEvent() } while (e.changes.any { it.pressed }) } finally { hold.cancel(); down = false }
                } }, Alignment.Center) { Icon(22.dp, Color(0xFF74747C).copy(alpha = if (end) .35f else 1f), 2f, *(if (d > 0) Icons.plus else Icons.minus)) }
        }
    }
}

// a blank print shrinks into the gallery key
@Composable
private fun Fly(t: Float, glass: Rect, key: Rect) {
    if (t <= 0f || t >= 1f || glass.isEmpty) return
    val ease = remember { CubicBezierEasing(.45f, 0f, .3f, 1f) }; val d = LocalDensity.current.density
    val e = ease.transform(t); val q = square(glass.width, glass.height)
    val w = q.w * .62f; val h = w * 1.17f; val x = glass.left + glass.width / 2; val y = glass.top + q.y + q.h / 2
    val a = (e / .25f).coerceAtMost(1f); val b = ((e - .25f) / .71f).coerceIn(0f, 1f); val c = ((e - .96f) / .04f).coerceIn(0f, 1f)
    val small = 26 * d / w
    Box(Modifier.size((w / d).dp, (h / d).dp).graphicsLayer {
        translationX = x + (key.center.x - x) * b - w / 2; translationY = y + (key.center.y - y) * b - h / 2
        rotationZ = -2 * a - 4 * b; val k = 1.06f - .06f * a + (small - 1) * b; scaleX = k; scaleY = k
    }.drawBehind {
        val alpha = (a - .1f * b) * (1 - c) // drawn into the colours, so the shadow isn't cut off
        shadow(0f, 14f, 26f, -6f, Color.Black.copy(alpha = .6f * alpha), 7.dp.toPx())
        drawRoundRect(Color.White, alpha = alpha, cornerRadius = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx()))
        drawRoundRect(UNDEVELOPED, Offset(size.width * .06f, size.height * .06f), Size(size.width * .88f, size.height * .73f), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), alpha = alpha)
    })
}
