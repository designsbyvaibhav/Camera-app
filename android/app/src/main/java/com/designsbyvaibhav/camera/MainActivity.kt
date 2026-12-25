package com.designsbyvaibhav.camera

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.TimeZone
import java.util.concurrent.Executors

private const val NO_CAMERA = "The camera is off. Allow camera access for this app to take photos."

// Photos are finished and saved here, one after the other. It outlives the screen on purpose.
private val lab = Executors.newSingleThreadExecutor()

class MainActivity : ComponentActivity() {
    private lateinit var s: State; private lateinit var finder: Finder; private lateinit var camera: Camera; private lateinit var feel: Feel
    private var asking = false
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> asking = false; if (ok) wake() else s.say(NO_CAMERA, true) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        s = State(Store(filesDir)); feel = Feel(this)
        finder = Finder { runOnUiThread { s.live = true } }
        camera = Camera(this, finder) { p -> if (p != null) s.say(p, true) else if (s.stays) s.hush() }
        lab.execute { val all = s.store.all(); runOnUiThread { val have = s.shots.map { it.id }.toSet(); s.shots.addAll(all.filter { it.id !in have }) } }
        copies()
        setContent { App(s, finder, feel, camera::zoomTo, ::shoot, ::keepOne) }
    }
    override fun onStart() { super.onStart(); s.still = !ValueAnimator.areAnimatorsEnabled(); finder.still = s.still; wake() }
    override fun onStop() { super.onStop(); camera.stop() }
    override fun onDestroy() { super.onDestroy(); camera.end(); finder.end() }

    private fun allowed() = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    @Suppress("DEPRECATION")
    private fun wake() {
        if (allowed()) { if (s.stays) s.hush(); camera.start(windowManager.defaultDisplay.rotation) }
        else if (!asking && !s.stays) { asking = true; ask.launch(Manifest.permission.CAMERA) }
    }
    private fun copies() { val c = applicationContext; Thread { if (Copies.run(c)) Copies.later(c) }.start() }

    // one press and you're done. False when there was nothing to take
    private fun shoot(view: Size): Boolean {
        if (!allowed()) {
            // Android stops asking after two refusals; from then on only its settings can change it
            if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) { asking = true; ask.launch(Manifest.permission.CAMERA) }
            else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            return false
        }
        if (!s.live || view.isEmpty()) { wake(); return false }
        feel.click(); feel.buzz(14)
        val t = System.currentTimeMillis(); val film = FILMS[s.film]
        val shot = newShot(t, TimeZone.getDefault().getOffset(t) / 1000, film.name); val c = applicationContext
        s.waiting.add(shot.id); s.shots.add(0, shot)
        camera.take(view.width, view.height) { px ->
            if (px == null) runOnUiThread { s.shots.remove(shot); s.waiting.remove(shot.id); s.say("The camera didn’t give a picture. Please try again.") }
            else lab.execute {
                develop(px, across(px), film, t)
                var told = false
                while (true) try { s.store.add(shot, px); break } catch (e: Exception) {
                    Log.e("Store", "not saved yet", e)
                    if (!told) { told = true; runOnUiThread { s.say("That photo isn’t saved yet. Keep the app open while it tries again.") } }
                    Thread.sleep(5000)
                }
                Copies.later(c); runOnUiThread { s.waiting.remove(shot.id) }
            }
        }
        return true
    }
    private suspend fun keepOne(x: Shot) = try {
        withContext(Dispatchers.IO) { keep(applicationContext, x, x.date, x.time) }; s.say("Saved to your phone’s gallery.")
    } catch (e: Exception) { s.say("That didn’t work. Please try again.") }
}

@Composable
fun App(s: State, finder: Finder?, feel: Feel?, zoomTo: (Float) -> Unit, shoot: (Size) -> Boolean, keep: suspend (Shot) -> Unit, startCards: Boolean = false) {
    val ease = remember { CubicBezierEasing(.3f, .9f, .3f, 1f) }
    val p by animateFloatAsState(if (s.gallery) 1f else 0f, tween(SLIDE, easing = ease))
    LaunchedEffect(p >= 1f) { finder?.paused = p >= 1f }
    val off = Modifier.clearAndSetSemantics {}
    Box(Modifier.fillMaxSize()) {
        Box((if (s.gallery) off else Modifier).fillMaxSize().graphicsLayer { translationY = -.22f * size.height * p }) {
            CameraScreen(s, finder, feel, zoomTo, shoot) { if (!s.stays) s.hush(); s.gallery = true }
        }
        if (p > 0f || s.gallery) Box((if (s.gallery) Modifier else off).fillMaxSize().graphicsLayer { translationY = size.height * (1 - p) }) {
            GalleryScreen(s, keep, { s.gallery = false }, startCards)
        }
        Toast(s, Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun Toast(s: State, modifier: Modifier) {
    var words by remember { mutableStateOf("") }; s.message?.let { words = it }
    val on = s.message != null && !(s.stays && s.gallery); val a by animateFloatAsState(if (on) 1f else 0f, tween(300))
    LaunchedEffect(s.said) { if (s.message != null && !s.stays) { delay(TOAST_SHOWS); s.hush() } }
    if (a > 0f) BasicText(words, modifier.safeDrawingPadding().padding(start = 38.dp, end = 38.dp, top = 38.dp).graphicsLayer { alpha = a; translationY = -16.dp.toPx() * (1 - a) }
        .fillMaxWidth().background(INK, RoundedCornerShape(14.dp)).padding(18.dp, 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = TextStyle(Color.White, 15.sp, fontFamily = TEXT, textAlign = TextAlign.Center, lineHeight = 21.sp))
}
