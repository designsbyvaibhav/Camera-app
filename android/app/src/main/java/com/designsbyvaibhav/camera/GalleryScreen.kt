package com.designsbyvaibhav.camera

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private fun style(size: Float, colour: Color, bold: Boolean = false, line: Float = 1f) =
    TextStyle(colour, size.sp, if (bold) FontWeight.SemiBold else FontWeight.Medium, fontFamily = NUM, textAlign = TextAlign.Center, lineHeight = (size * line).sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(false), lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

// The headings stay quiet, so the Polaroids get the attention.
private fun quiet(size: Float, colour: Color, bold: Boolean = false) = style(size, colour, bold).copy(fontFamily = QUIET)

private val hour = DateTimeFormatter.ofPattern("h:mm a", Locale.US); private val monthly = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val daily = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)
private val date = DateTimeFormatter.ofPattern("d MMMM", Locale.UK)
val Shot.time: String get() = whenTaken.format(hour).lowercase(); val Shot.date: String get() = whenTaken.format(daily)
private val Shot.today get() = whenTaken.toLocalDate() == LocalDate.now()

// The time that developing photos are drawn at. Tests set it.
var clock: () -> Long = System::currentTimeMillis
// How far a photo has developed. Far in the future means the clock was moved back since; don't make anyone wait for that.
fun developed(s: Shot, now: Long): Float { val age = now - s.t; return if (age >= DEVELOP || age < -DEVELOP) 1f else max(0f, age.toFloat() / DEVELOP) }
private fun along(p: Float, vararg k: Pair<Float, Float>): Float {
    val i = k.indexOfFirst { p <= it.first }; if (i < 0) return k.last().second; if (i == 0) return k[0].second
    val (a, x) = k[i - 1]; val (b, y) = k[i]; return x + (y - x) * (p - a) / (b - a)
}
fun picture(p: Float) = along(p, 0f to 0f, .12f to 0f, .45f to .22f, .75f to .6f, 1f to 1f)
fun wash(p: Float) = along(p, 0f to 0f, .06f to 0f, .35f to .4f, .75f to .28f, 1f to 0f)

private val cache = object : LruCache<String, ImageBitmap>(64 * 1024) { override fun sizeOf(k: String, v: ImageBitmap) = v.width * v.height * 4 / 1024 }

private fun gone(close: Float) = (1 - close / .4f).coerceIn(0f, 1f)
// While a photo develops, a pen draws a line around it. When it is back where it began, the photo is ready.
private fun DrawScope.around(p: Float, seed: Int, alpha: Float) {
    val w = size.width; val out = max(w * .021f, 2.7f.dp.toPx()); val pen = max(w * .0045f, .95f.dp.toPx()); val r = kotlin.random.Random(seed); fun off(k: Float) = (r.nextFloat() - .5f) * w * k
    val a = w * SIDE - out; val b = w * HEAD - out; val c = w * (1 - SIDE) + out; val d = w * (HEAD + 1 - 2 * SIDE) + out
    val line = Path().apply {
        moveTo(a - w * .004f, b + off(.004f)); var x0 = a; var y0 = b
        fun to(x: Float, y: Float) { val n = 6; for (i in 1..n) { val t = i / n.toFloat(); val e = if (i == n) 0f else .0045f; lineTo(x0 + (x - x0) * t + if (y == y0) 0f else off(e), y0 + (y - y0) * t + if (x == x0) 0f else off(e)) }; x0 = x; y0 = y }
        to(c, b); to(c, d); to(a, d); to(a, b - w * .008f)
    }
    val style = Stroke(pen, cap = StrokeCap.Round, join = StrokeJoin.Round); drawPath(line, PEN, .13f * alpha, style)
    val m = PathMeasure().apply { setPath(line, false) }; drawPath(Path().also { m.getSegment(0f, m.length * p, it) }, PEN, alpha, style)
}

// close: 0 is lying in the gallery, 1 is up close. tiny: too small to write on, so that only shows up close. zoom: how much bigger it is than the small one
@Composable
private fun Print(s: State, shot: Shot, width: Float, modifier: Modifier = Modifier, zoom: Float = 1f, close: () -> Float = { 0f }, player: (@Composable () -> Unit)? = null, tiny: Boolean = false) {
    val waiting = shot.id in s.waiting; val big = !tiny || zoom > 1.3f; val key = shot.id + if (big) "+" else "-"
    val image by produceState(cache[key] ?: cache[shot.id + "-"], key, waiting) {
        if (!waiting && cache[key] == null) withContext(Dispatchers.IO) {
            val path = s.store.file(shot).path; val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, o); o.inJustDecodeBounds = false; o.inSampleSize = 1
            while (o.outWidth / (o.inSampleSize * 2) >= (if (big) 1080 else 270)) o.inSampleSize *= 2
            BitmapFactory.decodeFile(path, o)?.asImageBitmap()
        }?.let { cache.put(key, it); value = it }
    }
    var p by remember(shot.id) { mutableFloatStateOf(developed(shot, clock())) }
    LaunchedEffect(shot.id, s.gallery) { while (s.gallery && p < 1f) { p = developed(shot, clock()); delay(if (s.still) 1000 else 100) } }
    val ready = p >= 1f && !waiting; val z = zoom; val pad = width * SIDE; val head = width * HEAD; val pic = width - 2 * pad; val strip = width * STRIP
    Box(modifier.size((width * z).dp, (width * (if (player != null) TALL + PLAYER else TALL) * z).dp).drawBehind {
        // it gets longer while it is lifted
        val long = if (player != null) TALL + PLAYER * close().coerceIn(0f, 1f) else TALL
        paper(FRAME_CORNER.dp.toPx(), Size(size.width, size.width * long))
    }.semantics(mergeDescendants = true) { contentDescription = (if (ready) "Photo taken ${shot.date}, ${shot.time}" else "Photo still developing") + if (shot.id in s.voices) ", with your voice" else "" }) {
        Spacer(Modifier.offset((pad * z).dp, (head * z).dp).size((pic * z).dp).clipToBounds().background(UNDEVELOPED).drawBehind {
            image?.let { drawImage(it, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()), alpha = picture(p), filterQuality = FilterQuality.High) }
            val w = wash(p); if (w > 0) drawRect(WASH, alpha = w)
        })
        Box(Modifier.offset(y = ((head + pic) * z).dp).size((width * z).dp, (strip * z).dp).clearAndSetSemantics {}) {
            if (shot.id in s.voices) Icon(((if (tiny) 13 else 17) * z).dp, PEN, 1.8f, *Icons.voice, modifier = Modifier.align(if (tiny) Alignment.Center else Alignment.CenterEnd).padding(end = if (tiny) 0.dp else (pad * z).dp).graphicsLayer { alpha = gone(close()) })
            fun here() = if (tiny) ((close() - .4f) / .6f).coerceIn(0f, 1f) else 1f // the writing comes when the marks have gone
            if (tiny && !big) Unit
            else {
                // faded with its colour: a layer would cut off letters that reach outside their line
                @Composable fun line(t: String, big: Float, space: Float, at: Float) =
                    BasicText(t, Modifier.fillMaxWidth().align(Alignment.Center).offset(y = (strip * z * (at - .5f)).dp), color = { PEN.copy(alpha = here()) }, style = style(width * z * big, PEN).copy(letterSpacing = space.em, fontFamily = HAND, fontWeight = FontWeight.Normal))
                line(shot.date, DATE_SIZE, 0f, DATE_AT); line(shot.time, TIME_SIZE, TIME_SPACE, TIME_AT)
            }
        }
        val pen by animateFloatAsState(if (ready) 0f else 1f, tween(900)); if (pen > 0) Spacer(Modifier.fillMaxSize().drawBehind { around(p, shot.id.hashCode(), pen) })
        player?.invoke()
    }
}

// A voice being played: the round key and the player on the Polaroid both work it
private class Playing(val x: Shot, val scope: CoroutineScope, val play: suspend (Shot, Float, (Float) -> Unit) -> Unit) {
    var at by mutableFloatStateOf(0f); private var job by mutableStateOf<Job?>(null); val on get() = job != null
    fun pause() { job?.cancel() }
    fun press() { if (on) pause() else job = scope.launch { try { play(x, at) { at = it }; at = 0f } finally { job = null } } }
}

@Composable
fun Round(what: String, modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) = Pressable(what, modifier.size(62.dp), { floating(size.width / 2); pressed(it, size.width / 2) }, onClick, content)
@Composable
private fun PlayKey(playing: Playing, modifier: Modifier, press: () -> Unit) = Pressable(if (playing.on) "Pause your voice" else "Play your voice", modifier.size(62.dp), {
    floating(size.width / 2); pressed(it, size.width / 2)
    if (playing.at > 0) { val i = 5.dp.toPx(); drawArc(PEN, -90f, 360 * playing.at, false, Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), style = Stroke(2.5f.dp.toPx(), cap = StrokeCap.Round)) }
}, press) { Icon(24.dp, Color(0xFF6C6C74), 1.7f, *(if (playing.on) Icons.pause else Icons.play)) }

// What to save of a photo with words. Without them there is nothing to choose.
@Composable
private fun Choice(s: State, x: Shot, words: String, modifier: Modifier, polaroid: () -> Unit, poster: () -> Unit) {
    var shown by remember { mutableStateOf(false) }; val a by animateFloatAsState(if (shown) 1f else 0f, tween(if (s.still) 0 else 180)); LaunchedEffect(Unit) { shown = true }
    Row(modifier.graphicsLayer { alpha = a; scaleX = .92f + .08f * a; scaleY = scaleX; transformOrigin = TransformOrigin(.88f, 1f); compositingStrategy = CompositingStrategy.ModulateAlpha }.drawBehind {
        val c = TAB_CORNER.dp.toPx(); shadow(0f, 18f, 40f, -8f, Color(0x6B3C405A), c); shadow(0f, 2f, 6f, 0f, Color(0x293C405A), c)
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFBFBFD), Color(0xFFE9EAF0))), cornerRadius = CornerRadius(c))
    }.clickable(null, null) {}.padding(8.dp)) {
        @Composable fun one(what: String, says: String, pick: () -> Unit, look: @Composable () -> Unit) = Column(Modifier.clickable(null, null, role = Role.Button, onClick = pick).clearAndSetSemantics { contentDescription = says; role = Role.Button; onClick { pick(); true } }.padding(14.dp, 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(132.dp), Alignment.Center) { look() }
            BasicText(what, Modifier.padding(top = 12.dp), style = style(17f, INK))
        }
        one("Polaroid", "Save the Polaroid", polaroid) { Print(s, x, 92f, close = { 1f }) }
        one("A4 poster", "Make an A4 poster", poster) { Sheet(posterOf(s, x, words, 300), Modifier.size(92.dp, 130.dp)) }
    }
}

// The voice, drawn on the Polaroid with the same pen: play, one line for the sound, and the time
@Composable
private fun Player(s: State, playing: Playing, w: Float, close: () -> Float, speaks: Boolean, press: () -> Unit) {
    val x = playing.x; val at = playing.at; val on = playing.on
    val wave by produceState<Wave?>(null) { value = s.wave(x.id) }
    // a voice that can't be read yet gets a calm line
    val levels = wave?.levels ?: List(WAVES) { .25f }
    // all of the white under the time can be tapped, from edge to edge
    val from = TALL - .07f
    Row(Modifier.offset(y = (w * from).dp).size(w.dp, (w * (TALL + PLAYER - from)).dp).graphicsLayer { alpha = ((close() - .55f) / .45f).coerceIn(0f, 1f) }
        .clickable(null, null, role = Role.Button, onClick = press)
        .then(if (speaks) Modifier.semantics { contentDescription = if (on) "Pause your voice" else "Play your voice" } else Modifier.clearAndSetSemantics {}) // up close the round key speaks for it
        .padding(start = (w * SIDE).dp, end = (w * SIDE).dp, bottom = (w * (PLAYER - (PLAYER_AT - TALL) - (PLAYER_AT - from))).dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size((w * .052f).dp).drawWithCache {
            val k = size.width / 24; val m = Matrix().apply { scale(k, k) }
            val lines = (if (on) PAUSE else PLAY).map { ink(PathParser().parsePathString(it).toPath().apply { transform(m) }, w.dp.toPx() * PEN_WIDTH) }
            onDrawBehind { for (l in lines) drawPath(l, PEN) }
        })
        Spacer(Modifier.padding(start = (w * .04f).dp, end = (w * .03f).dp).weight(1f).height((w * SWING).dp).drawWithCache {
            val line = ink(scribble(levels, size, x.id.hashCode()), w.dp.toPx() * PEN_WIDTH)
            onDrawBehind {
                val to = size.width * at; val far = size.width
                if (at <= 0f) drawPath(line, PEN) else {
                    clipRect(-far, -far, to, 2 * far) { drawPath(line, PEN) }
                    clipRect(to, -far, size.width + far, 2 * far) { drawPath(line, PEN.copy(alpha = .32f)) }
                }
            }
        })
        val sec = (wave?.seconds ?: 0).let { if (at > 0) (it * at).toInt() else it }
        BasicText(if (wave == null) "" else "%d:%02d".format(sec / 60, sec % 60), Modifier.width((w * .1f).dp).clearAndSetSemantics {}, style = style(w * TIME_SIZE * .9f, PEN).copy(letterSpacing = TIME_SPACE.em, fontFamily = HAND, fontWeight = FontWeight.Normal, textAlign = TextAlign.End), maxLines = 1, softWrap = false)
    }
}
// One pen line that goes up and down with the sound, without lifting the pen. It leans like the letters
// and is never quite even; the same voice always gets the same line.
private fun scribble(levels: List<Float>, size: Size, seed: Int) = Path().apply {
    val r = kotlin.random.Random(seed); val step = size.width / (levels.size + 1); val mid = size.height / 2; moveTo(0f, mid); var x0 = 0f; var y0 = mid
    fun lean(x: Float, y: Float) = x - (y - mid) * .27f
    for (i in 0..levels.size) {
        val last = i == levels.size; val x = step * (i + 1) + if (last) 0f else step * (r.nextFloat() - .5f) * .3f
        val y = if (last) mid else mid + (if (i % 2 == 0) -1 else 1) * size.height / 2 * (.35f + .65f * levels[i]) * (.82f + .18f * r.nextFloat())
        val h = (x - x0) * .42f; cubicTo(lean(x0 + h, y0), y0, lean(x - h, y), y, lean(x, y), y); x0 = x; y0 = y
    }
}

private class Lying(val width: Float) { var at: LayoutCoordinates? = null }
private class Place(val x: Float, val y: Float, val turn: Float, val scale: Float)
// where a small Polaroid lies on the screen, tilt and all
private fun Lying.place(): Place? {
    val c = at?.takeIf { it.isAttached } ?: return null; val w = c.size.width.toFloat()
    val a = c.localToRoot(Offset.Zero); val b = c.localToRoot(Offset(w, 0f)); val m = c.localToRoot(Offset(w / 2, c.size.height / 2f))
    return Place(m.x, m.y, Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat(), hypot(b.x - a.x, b.y - a.y))
}

@Composable
fun GalleryScreen(s: State, keep: suspend (Shot) -> Unit, play: suspend (Shot, Float, (Float) -> Unit) -> Unit, back: () -> Unit, startCards: Boolean = false) {
    var cards by remember { mutableStateOf(startCards) }
    var up by remember { mutableStateOf<Shot?>(null) }; val lift = remember { Animatable(0f) }; val scope = rememberCoroutineScope()
    val lying = remember { HashMap<String, Lying>() }; val time = rememberLazyListState(); val card = rememberLazyListState()
    val list = if (cards) card else time
    val days by remember { derivedStateOf { s.shots.withIndex().groupBy { it.value.whenTaken.toLocalDate() }.values.toList() } }
    LaunchedEffect(s.gallery) { if (s.gallery) list.scrollToItem(0) }
    var going by remember { mutableStateOf(false) }
    val ease = remember { CubicBezierEasing(.3f, .85f, .25f, 1f) }
    fun raise(x: Shot) { if (up == null) { up = x; going = false; scope.launch { lift.snapTo(0f); lift.animateTo(1f, tween(LIFT_UP, easing = ease)) } } }
    fun lower() { if (up != null && !going) { going = true; scope.launch { lift.animateTo(0f, tween(LIFT_DOWN, easing = ease)); up = null; going = false } } }
    val voices = remember { HashMap<String, Playing>() }; fun voice(x: Shot) = voices.getOrPut(x.id) { Playing(x, scope, play) }
    fun press(x: Shot) { for (v in voices.values) if (v.x != x) v.pause(); voice(x).press() } // one at a time
    LaunchedEffect(s.gallery) { if (!s.gallery) { voices.values.forEach { it.pause() }; voices.clear() } }
    BackHandler(s.gallery && up == null, back); BackHandler(up != null, ::lower)

    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { body() }) {
        val inset = WindowInsets.safeDrawing.asPaddingValues(); val top = inset.calculateTopPadding(); val bottom = inset.calculateBottomPadding()
        val room = PaddingValues(top = 98.dp + top, bottom = 130.dp + bottom)
        val W = maxWidth.value; val H = maxHeight
        if (s.shots.isEmpty()) Empty(back)
        else if (!cards) LazyColumn(Modifier.fillMaxSize(), time, PaddingValues(top = 92.dp + top, bottom = 130.dp + bottom)) {
            val width = (W - 2 * EDGE) / ACROSS; val tall = width * TALL + 10
            itemsIndexed(days, { _, d -> d[0].value.id }) { i, d ->
                Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
                    Day(d[0].value)
                    d.chunked(ACROSS).forEachIndexed { line, row ->
                        Box(Modifier.padding(start = EDGE.dp).height(tall.dp)) {
                            row.forEachIndexed { n, (nr, x) -> key(x.id) {
                                val l = remember(width) { Lying(width) }; lying[x.id] = l
                                // counted from the oldest, so a photo always lies the way it first landed
                                val k = (s.shots.size - 1 - nr).mod(TILTS.size)
                                Print(s, x, width, Modifier.offset((n * width).dp).graphicsLayer {
                                    // rows grow and settle as they come up from the bottom
                                    val y = (time.layoutInfo.visibleItemsInfo.find { it.index == i }?.offset ?: 0) + (92 + 39 + line * tall).dp.toPx() + top.toPx()
                                    val p = if (s.still) 1f else ((H.toPx() - y) / (H.toPx() * .22f)).coerceIn(0f, 1f); val e = 1 - (1 - p).pow(3)
                                    translationY = (DROPS[k] + (1 - e) * 24).dp.toPx(); rotationZ = TILTS[k] * (3 - 2 * e); scaleX = .8f + .2f * e; scaleY = scaleX
                                    alpha = if (up == x) 0f else 1f
                                }.onGloballyPositioned { l.at = it }.clickable(null, null, role = Role.Button) { raise(x) }, tiny = true)
                            } }
                        }
                    }
                }
            }
        }
        else LazyColumn(Modifier.fillMaxSize(), card, room) {
            val width = min(CARD, W - 40)
            itemsIndexed(s.shots, { _, x -> x.id }) { _, x ->
                Box(Modifier.fillMaxWidth().padding(bottom = 28.dp), Alignment.Center) {
                    val l = remember(width) { Lying(width) }; lying[x.id] = l
                    Print(s, x, width, Modifier.graphicsLayer { alpha = if (up == x) 0f else 1f }.onGloballyPositioned { l.at = it }.clickable(null, null, role = Role.Button) { raise(x) },
                        close = { 1f }, player = if (x.id in s.voices) { { Player(s, voice(x), width, { 1f }, up == null) { press(x) } } } else null)
                }
                DisposableEffect(x.id) { onDispose { voices[x.id]?.pause() } } // out of sight, out of hearing
            }
        }

        if (s.shots.isNotEmpty()) {
            val first by remember(list) { derivedStateOf { val i = list.layoutInfo; i.visibleItemsInfo.lastOrNull { it.offset < 52 * i.viewportSize.width / W }?.index ?: 0 } }
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color(0xFFF5F5F7), .62f to Color(0xFFF5F5F7), 1f to Color(0x00F5F5F7))).padding(top = 28.dp + top, bottom = 26.dp), Alignment.Center) {
                val month by animateFloatAsState(if (s.message != null && !s.stays) 0f else 1f, tween(200)) // it makes room for a message
                BasicText((if (cards) s.shots.getOrNull(first) else days.getOrNull(first)?.first()?.value)?.whenTaken?.format(monthly) ?: "", Modifier.graphicsLayer { alpha = month }.semantics { heading() }, style = quiet(14.5f, Color(0xFF45454D), true))
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp + bottom), Arrangement.SpaceBetween) {
            Pressable("Back to camera", Modifier.size(62.dp), { floating(18.dp.toPx()); pressed(it, 18.dp.toPx()) }, back) { Icon(26.dp, Color(0xFF6C6C74), 1.7f, *Icons.camera) }
            if (s.shots.isNotEmpty()) Row(Modifier.size(128.dp, 62.dp).drawBehind { floating(18.dp.toPx()) }) {
                for (c in listOf(false, true)) {
                    val on = cards == c; val p by animateFloatAsState(if (on) 1f else 0f, tween(200))
                    val shape = if (c) RoundedCornerShape(7.dp, 18.dp, 18.dp, 7.dp) else RoundedCornerShape(18.dp, 7.dp, 7.dp, 18.dp)
                    Box(Modifier.weight(1f).fillMaxHeight().clip(shape).drawBehind {
                        if (p > 0) { drawRect(Color(0xFFA9ADBC).copy(alpha = .28f * p)); inner(5f, 6f, 11f, Color(0xFF868B9C).copy(alpha = .5f * p), 12.dp.toPx()); inner(-3f, -4f, 7f, Color.White.copy(alpha = .6f * p), 12.dp.toPx()) }
                    }.clickable(null, null, role = Role.Tab) { cards = c; scope.launch { (if (c) card else time).scrollToItem(0) } }.semantics { contentDescription = if (c) "Cards" else "Timeline"; selected = on }, Alignment.Center) {
                        Icon(24.dp, if (on) INK else Color(0xFF6C6C74), 1.7f, *(if (c) Icons.cards else Icons.time))
                    }
                }
            }
        }

        val x = up; val l = x?.let { lying[it.id] }
        if (x != null && l != null) {
            val spoken = x.id in s.voices; val h = l.width * if (spoken) TALL + PLAYER else TALL
            val zoom = min(min(WIDEST, W - 36) / l.width, (H.value - 28 - top.value - 112 - bottom.value) / h)
            val density = LocalDensity.current.density; val grown = { if (cards) 1f else lift.value } // in Cards it is written on and has its player already
            val playing = voice(x); val press = { if (!going) press(x) }
            LaunchedEffect(going) { if (going) playing.pause() }
            Box(Modifier.fillMaxSize().drawBehind { drawRect(VEIL, alpha = lift.value.coerceIn(0f, 1f)) }.clickable(null, null) { lower() }.clearAndSetSemantics {})
            Box(Modifier.fillMaxSize().padding(top = 28.dp + top, bottom = 112.dp + bottom), Alignment.Center) {
                var middle by remember { mutableStateOf(Offset.Zero) }
                Box(Modifier.onGloballyPositioned { middle = it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)) }) {
                    Print(s, x, l.width, Modifier.graphicsLayer {
                        val t = lift.value; val o = l.place(); if (o == null) { alpha = t; return@graphicsLayer }
                        val k = o.scale / (l.width * zoom * density)
                        // in the timeline the small one has no player, so its middle lies higher
                        val up = if (spoken && !cards) l.width * zoom * density * PLAYER / 2 * k else 0f; val a = Math.toRadians(o.turn.toDouble())
                        translationX = (o.x - middle.x - up * sin(a).toFloat()) * (1 - t); translationY = (o.y - middle.y + up * cos(a).toFloat()) * (1 - t); rotationZ = o.turn * (1 - t)
                        scaleX = k + (1 - k) * t; scaleY = scaleX
                    }.clickable(null, null) { lower() }, zoom, grown, if (spoken) { { Player(s, playing, l.width * zoom, grown, false, press) } } else null, tiny = !cards)
                }
            }
            var now by remember { mutableLongStateOf(clock()) }
            LaunchedEffect(x) { while (developed(x, now) < 1f) { delay(500); now = clock() } }
            // A poster is only offered once there are words for it. Without them nobody hears about it, and save saves the Polaroid.
            LaunchedEffect(x.id, spoken) { if (spoken) s.listen(x.id) }; val words = s.words[x.id]
            val ready = developed(x, now) >= 1f && x.id !in s.waiting
            var saving by remember { mutableStateOf(false) }; var choosing by remember { mutableStateOf(false) }; var making by remember { mutableStateOf(false) }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp + bottom).graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = lift.value.coerceIn(0f, 1f) }) {
                if (spoken) PlayKey(playing, Modifier.align(Alignment.CenterStart), press)
                Round("Close", Modifier.align(Alignment.Center), ::lower) { Icon(24.dp, Color(0xFF6C6C74), 1.7f, *Icons.close) }
                Round("Save to your phone", Modifier.align(Alignment.CenterEnd), {
                    if (!ready) s.say("Still developing…")
                    else if (words != null) choosing = !choosing
                    else if (!saving) { saving = true; scope.launch { keep(x); saving = false } }
                }) { Icon(24.dp, Color(0xFF6C6C74).copy(alpha = if (ready) 1f else .35f), 1.7f, *Icons.save) }
            }
            BackHandler(choosing) { choosing = false }
            if (choosing && words != null) {
                Box(Modifier.fillMaxSize().clickable(null, null) { choosing = false }.clearAndSetSemantics {})
                Choice(s, x, words, Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 100.dp + bottom), { choosing = false; if (!saving) { saving = true; scope.launch { keep(x); saving = false } } }) { choosing = false; playing.pause(); making = true }
            }
            if (making && words != null) PosterScreen(s, x, words, { PlayKey(playing, it, press) }) { playing.pause(); making = false }
        }
    }
}

@Composable
private fun Day(x: Shot) = Row(Modifier.padding(start = (EDGE + 2).dp, bottom = 15.dp).height(24.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
    BasicText(if (x.today) "Today" else x.whenTaken.format(date), style = quiet(12f, Color(0xFF5E5E67)))
}

@Composable
private fun BoxScope.Empty(back: () -> Unit) {
    val w = 230f; val pic = w * (1 - 2 * SIDE)
    Box(Modifier.align(Alignment.Center).size(w.dp, (w * TALL).dp).drawBehind { paper(FRAME_CORNER.dp.toPx()) }.clickable(null, null, role = Role.Button, onClick = back)) {
        Box(Modifier.offset((w * SIDE).dp, (w * HEAD).dp).size(pic.dp).background(Color(0xFFE9E9EC)), Alignment.Center) { Icon(44.dp, Color(0xFFA5A5AF), 1.2f, *Icons.camera) }
        Box(Modifier.align(Alignment.BottomCenter).size(w.dp, (w * STRIP).dp), Alignment.Center) { BasicText("Take your first one", style = style(17f, MUTE)) }
    }
}
