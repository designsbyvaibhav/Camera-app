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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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

private val hour = DateTimeFormatter.ofPattern("h:mm a", Locale.US); private val monthly = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val daily = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK); private val week = DateTimeFormatter.ofPattern("EEE", Locale.UK)
val Shot.time: String get() = whenTaken.format(hour).lowercase(); val Shot.date: String get() = whenTaken.format(daily)
private val Shot.today get() = whenTaken.toLocalDate() == LocalDate.now()
private val Shot.weekday get() = if (today) "Today" else whenTaken.format(week)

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
fun left(p: Float): String { val c = ceil((1 - p) * DEVELOP / 1000 - .01f).toInt(); return if (c > 60) "${ceil(c / 60f).toInt()} min left" else if (c > 10) "${ceil(c / 10f).toInt() * 10} sec left" else "Almost there" }

private val cache = object : LruCache<String, ImageBitmap>(64 * 1024) { override fun sizeOf(k: String, v: ImageBitmap) = v.width * v.height * 4 / 1024 }

// p: 0 is lying in the gallery, 1 is up close. zoom: how much bigger it is than the small one
@Composable
private fun Print(s: State, shot: Shot, width: Float, pad: Float, text: Float, top: Float, bottom: Float, modifier: Modifier = Modifier, zoom: Float = 1f, close: (() -> Float)? = null, shade: Boolean = true) {
    val waiting = shot.id in s.waiting; val big = zoom > 1.3f; val key = shot.id + if (big) "+" else ""
    val image by produceState(cache[key] ?: cache[shot.id], key, waiting) {
        if (!waiting && cache[key] == null) withContext(Dispatchers.IO) {
            val path = s.store.file(shot).path; val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, o); o.inJustDecodeBounds = false; o.inSampleSize = 1
            while (o.outWidth / (o.inSampleSize * 2) >= (if (big) 1080 else 540)) o.inSampleSize *= 2
            BitmapFactory.decodeFile(path, o)?.asImageBitmap()
        }?.let { cache.put(key, it); value = it }
    }
    var p by remember(shot.id) { mutableFloatStateOf(developed(shot, clock())) }
    LaunchedEffect(shot.id, s.gallery) { while (s.gallery && p < 1f) { p = developed(shot, clock()); delay(if (s.still) 1000 else 100) } }
    val ready = p >= 1f && !waiting; val z = zoom; val pic = width - 2 * pad; val strip = top + bottom + text
    Box(modifier.size((width * z).dp, ((pad + pic + strip) * z).dp).drawBehind {
        val c = 8 * z
        if (shade) { shadow(0f, 22f, 34f, -14f, Color(0x472A2A3A), c.dp.toPx()); shadow(0f, 1f, 2f, 0f, Color(0x142A2A3A), c.dp.toPx()) }
        drawRoundRect(Color.White, cornerRadius = CornerRadius(c.dp.toPx()))
    }.semantics(mergeDescendants = true) { contentDescription = (if (ready) "Photo taken ${shot.date}, ${shot.time}" else "Photo still developing") + if (shot.id in s.voices) ", with your voice" else "" }) {
        Spacer(Modifier.offset((pad * z).dp, (pad * z).dp).size((pic * z).dp).clip(RoundedCornerShape((4 * z).dp)).background(UNDEVELOPED).drawBehind {
            image?.let { drawImage(it, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()), alpha = picture(p), filterQuality = FilterQuality.High) }
            val w = wash(p); if (w > 0) drawRect(WASH, alpha = w)
        })
        Box(Modifier.offset(y = ((pad + pic) * z).dp).size((width * z).dp, (strip * z).dp).clearAndSetSemantics {}) {
            if (shot.id in s.voices) Icon((17 * z).dp, MUTE, 1.8f, *Icons.voice, modifier = Modifier.align(Alignment.CenterEnd).padding(end = (pad * z).dp).graphicsLayer { alpha = 1 - (close?.invoke() ?: 0f).coerceIn(0f, 1f) })
            if (!ready) Row(Modifier.fillMaxWidth().padding(top = ((top - 2) * z).dp), Arrangement.Center, Alignment.CenterVertically) {
                Spacer(Modifier.size((17 * z).dp).drawBehind {
                    val w = 2.4f * z.dp.toPx(); val r = Size(size.width - w, size.height - w); val o = Offset(w / 2, w / 2)
                    drawArc(Color(0xFFDCDCE1), 0f, 360f, false, o, r, style = Stroke(w)); drawArc(INK, -90f, 360 * p, false, o, r, style = Stroke(w))
                })
                Spacer(Modifier.width((8 * z).dp)); BasicText(if (p >= 1f) "Almost there" else left(p), style = style(text * z, INK).copy(fontFeatureSettings = "tnum"))
            } else {
                @Composable fun line(t: String, colour: Color, shown: () -> Float = { 1f }, layer: GraphicsLayerScope.() -> Unit) =
                    BasicText(t, Modifier.fillMaxWidth().align(Alignment.Center).graphicsLayer(layer), style = style(text * z, colour), color = { colour.copy(alpha = shown()) })
                val h = strip * z; val c = close
                if (c != null) line(shot.date, INK, { ((c() - .4f) / .6f).coerceIn(0f, 1f) }) { translationY = (h * (.35f - .5f)).dp.toPx() }
                line(shot.time, MUTE) { val u = c?.invoke() ?: 0f; translationY = (h * (.48f + .22f * u - .5f)).dp.toPx(); scaleX = 1 - .3f * u; scaleY = scaleX }
            }
        }
    }
}

private class Lying(val width: Float, val pad: Float, val text: Float, val top: Float, val bottom: Float) { var at: LayoutCoordinates? = null }
private class Place(val x: Float, val y: Float, val turn: Float, val scale: Float)
// where a small Polaroid lies on the screen, tilt and all
private fun Lying.place(): Place? {
    val c = at?.takeIf { it.isAttached } ?: return null; val w = c.size.width.toFloat()
    val a = c.localToRoot(Offset.Zero); val b = c.localToRoot(Offset(w, 0f)); val m = c.localToRoot(Offset(w / 2, c.size.height / 2f))
    return Place(m.x, m.y, Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat(), hypot(b.x - a.x, b.y - a.y))
}

@Composable
fun GalleryScreen(s: State, keep: suspend (Shot) -> Unit, play: suspend (Shot, (Float) -> Unit) -> Unit, back: () -> Unit, startCards: Boolean = false) {
    var cards by remember { mutableStateOf(startCards) }
    var up by remember { mutableStateOf<Shot?>(null) }; val lift = remember { Animatable(0f) }; val scope = rememberCoroutineScope()
    val lying = remember { HashMap<String, Lying>() }; val time = rememberLazyListState(); val card = rememberLazyListState()
    val list = if (cards) card else time
    LaunchedEffect(s.gallery) { if (s.gallery) list.scrollToItem(0) }
    var going by remember { mutableStateOf(false) }
    val ease = remember { CubicBezierEasing(.3f, .85f, .25f, 1f) }
    fun raise(x: Shot) { if (up == null) { up = x; going = false; scope.launch { lift.snapTo(0f); lift.animateTo(1f, tween(LIFT_UP, easing = ease)) } } }
    fun lower() { if (up != null && !going) { going = true; scope.launch { lift.animateTo(0f, tween(LIFT_DOWN, easing = ease)); up = null; going = false } } }
    BackHandler(s.gallery && up == null, back); BackHandler(up != null, ::lower)

    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { body() }) {
        val inset = WindowInsets.safeDrawing.asPaddingValues(); val top = inset.calculateTopPadding(); val bottom = inset.calculateBottomPadding()
        val room = PaddingValues(top = 98.dp + top, bottom = 130.dp + bottom)
        val W = maxWidth.value; val H = maxHeight
        if (s.shots.isEmpty()) Empty(back)
        else if (!cards) LazyColumn(Modifier.fillMaxSize().drawBehind { val from = if (time.firstVisibleItemIndex > 0) 0f else max(0f, (98.dp + top).toPx() - time.firstVisibleItemScrollOffset); drawRect(LINE, Offset(79.dp.toPx(), from), Size(1.dp.toPx(), size.height - from)) }, time, room) {
            val space = W - 116; val width = min(222f, space * .86f); val pad = min(16f, space * .05f)
            itemsIndexed(s.shots, { _, x -> x.id }) { i, x ->
                val day = i == 0 || s.shots[i - 1].whenTaken.toLocalDate() != x.whenTaken.toLocalDate()
                Box(Modifier.fillMaxWidth().padding(top = if (day && i > 0) 46.dp else 0.dp, bottom = 4.dp)) {
                    if (day) Day(x)
                    val l = remember(width) { Lying(width, pad, 17f, 15f, 17f) }; lying[x.id] = l
                    val shift = if (day && i > 0) 46 else 0
                    Print(s, x, width, pad, 17f, 15f, 17f, Modifier.padding(start = 102.dp).graphicsLayer {
                        val from = time.layoutInfo.visibleItemsInfo.find { it.index == i }?.offset
                        val y = (from ?: 0) + (98 + shift).dp.toPx() + top.toPx()
                        val p = if (s.still) 1f else ((H.toPx() - y - 44.dp.toPx()) / (H.toPx() * .42f)).coerceIn(0f, 1f); val e = 1 - (1 - p).pow(3)
                        // counted from the oldest, so a photo always lies the way it first landed
                        val k = s.shots.size - 1 - i; val d = if (k % 2 == 1) 1 else -1; val n = k % TILTS.size
                        translationX = (OFFSETS[n] * .8f + (1 - e) * d * 30).dp.toPx(); translationY = ((1 - e) * 50).dp.toPx()
                        rotationZ = TILTS[n] + (1 - e) * d * 10; scaleX = .6f + .4f * e; scaleY = scaleX
                        alpha = if (up == x) 0f else 1f
                    }.onGloballyPositioned { l.at = it }.clickable(null, null, role = Role.Button) { raise(x) })
                }
            }
        }
        else LazyColumn(Modifier.fillMaxSize(), card, room) {
            val shelf = W - 40 - 86; val width = min(178f, shelf * .78f); val pad = min(16f, shelf * .05f)
            itemsIndexed(s.shots, { _, x -> x.id }) { _, x ->
                Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp).fillMaxWidth().height(IntrinsicSize.Min).drawBehind {
                    val c = 14.dp.toPx(); shadow(0f, 14f, 24f, -14f, Color(0x382A2A3A), c); shadow(0f, 1f, 2f, 0f, Color(0x0F2A2A3A), c)
                }.clip(RoundedCornerShape(14.dp)).background(Color.White)) {
                    Column(Modifier.width(86.dp).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) {
                        BasicText("${x.whenTaken.dayOfMonth}", style = style(44f, if (x.today) HOT else INK, true, .9f)); Spacer(Modifier.height(7.dp)); BasicText(x.weekday, style = style(15f, MUTE))
                    }
                    Box(Modifier.weight(1f).background(Color(0xFFE6E7EC)).padding(top = 20.dp, bottom = 22.dp), Alignment.Center) {
                        val l = remember(width) { Lying(width, pad, 16f, 12f, 14f) }; lying[x.id] = l
                        Print(s, x, width, pad, 16f, 12f, 14f, Modifier.graphicsLayer { alpha = if (up == x) 0f else 1f }.onGloballyPositioned { l.at = it }.clickable(null, null, role = Role.Button) { raise(x) })
                    }
                }
            }
        }

        if (s.shots.isNotEmpty()) {
            val first by remember(list) { derivedStateOf { val i = list.layoutInfo; i.visibleItemsInfo.lastOrNull { it.offset < 52 * i.viewportSize.width / W }?.index ?: 0 } }
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color(0xFFF5F5F7), .62f to Color(0xFFF5F5F7), 1f to Color(0x00F5F5F7))).padding(top = 28.dp + top, bottom = 26.dp), Alignment.Center) {
                BasicText(s.shots.getOrNull(first)?.whenTaken?.format(monthly) ?: "", Modifier.semantics { heading() }, style = style(21f, INK, true, 1.1f))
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
            val h = l.width - l.pad + l.top + l.bottom + l.text
            val zoom = min(min(WIDEST, W - 36) / l.width, (H.value - 28 - top.value - 112 - bottom.value) / h)
            val density = LocalDensity.current.density
            Box(Modifier.fillMaxSize().drawBehind { drawRect(VEIL, alpha = lift.value.coerceIn(0f, 1f)) }.clickable(null, null) { lower() }.clearAndSetSemantics {})
            Box(Modifier.fillMaxSize().padding(top = 28.dp + top, bottom = 112.dp + bottom), Alignment.Center) {
                var middle by remember { mutableStateOf(Offset.Zero) }
                Box(Modifier.onGloballyPositioned { middle = it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)) }) {
                    Print(s, x, l.width, l.pad, l.text, l.top, l.bottom, Modifier.graphicsLayer {
                        val t = lift.value; val o = l.place(); if (o == null) { alpha = t; return@graphicsLayer }
                        translationX = (o.x - middle.x) * (1 - t); translationY = (o.y - middle.y) * (1 - t); rotationZ = o.turn * (1 - t)
                        val k = o.scale / (l.width * zoom * density); scaleX = k + (1 - k) * t; scaleY = scaleX
                    }.clickable(null, null) { lower() }, zoom, { lift.value })
                }
            }
            var now by remember { mutableLongStateOf(clock()) }
            LaunchedEffect(x) { while (developed(x, now) < 1f) { delay(500); now = clock() } }
            val ready = developed(x, now) >= 1f && x.id !in s.waiting
            var saving by remember { mutableStateOf(false) }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp + bottom).graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = lift.value.coerceIn(0f, 1f) }) {
                if (x.id in s.voices) {
                    var at by remember { mutableFloatStateOf(0f) }; var job by remember { mutableStateOf<Job?>(null) }; val here = rememberCoroutineScope()
                    LaunchedEffect(going) { if (going) job?.cancel() }
                    val on = job != null
                    Pressable(if (on) "Stop your voice" else "Play your voice", Modifier.size(62.dp).align(Alignment.CenterStart), {
                        floating(size.width / 2); pressed(it, size.width / 2)
                        if (on) { val w = 2.5f.dp.toPx(); val i = 5.dp.toPx(); drawArc(INK, -90f, 360 * at, false, Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), style = Stroke(w, cap = StrokeCap.Round)) }
                    }, {
                        val now = job
                        if (now != null) now.cancel() else if (!going) { at = 0f; job = here.launch { try { play(x) { at = it } } finally { job = null } } }
                    }) { Icon(24.dp, Color(0xFF6C6C74), 1.7f, *(if (on) Icons.stop else Icons.play)) }
                }
                val round: DrawScope.(Float) -> Unit = { floating(size.width / 2); pressed(it, size.width / 2) }
                Pressable("Close", Modifier.size(62.dp).align(Alignment.Center), round, ::lower) { Icon(24.dp, Color(0xFF6C6C74), 1.7f, *Icons.close) }
                Pressable("Save to your phone", Modifier.size(62.dp).align(Alignment.CenterEnd), round, {
                    if (!ready) s.say("Still developing. You can save it when it’s ready.")
                    else if (!saving) { saving = true; scope.launch { keep(x); saving = false } }
                }) { Icon(24.dp, Color(0xFF6C6C74).copy(alpha = if (ready) 1f else .35f), 1.7f, *Icons.save) }
            }
        }
    }
}

@Composable
private fun Day(x: Shot) {
    val colour = if (x.today) HOT else INK
    Column(Modifier.padding(top = 14.dp).width(62.dp), horizontalAlignment = Alignment.End) {
        BasicText("${x.whenTaken.dayOfMonth}", style = style(38f, colour, true, .9f)); Spacer(Modifier.height(7.dp)); BasicText(x.weekday, style = style(15f, MUTE))
    }
    Spacer(Modifier.padding(start = 71.dp, top = 23.dp).size(17.dp).background(Color(0xFFF2F2F5), CircleShape).padding(5.dp).background(colour, CircleShape))
}

@Composable
private fun BoxScope.Empty(back: () -> Unit) {
    Column(Modifier.align(Alignment.Center).width(230.dp).drawBehind {
        shadow(0f, 22f, 34f, -14f, Color(0x472A2A3A), 8.dp.toPx()); drawRoundRect(Color.White, cornerRadius = CornerRadius(8.dp.toPx()))
    }.clickable(null, null, role = Role.Button, onClick = back).padding(start = 14.dp, end = 14.dp, top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(202.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFF0F0F3)), Alignment.Center) { Icon(44.dp, Color(0xFFA5A5AF), 1.2f, *Icons.camera) }
        BasicText("Take your first one", Modifier.padding(top = 15.dp, bottom = 17.dp), style = style(17f, MUTE))
    }
}
