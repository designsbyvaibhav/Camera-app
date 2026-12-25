package com.designsbyvaibhav.camera

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt

const val CAMERA_FAILED = "The camera couldn’t start. Press the shutter to try again."

// The phone's camera. onProblem gets a sentence, or null when everything works again.
class Camera(private val context: Context, private val finder: Finder, private val onProblem: (String?) -> Unit) : LifecycleOwner {
    private val life = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = life
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var camera: androidx.camera.core.Camera? = null
    private var capture: ImageCapture? = null
    private var wanted = false; private var starting = false; private var busy = 0
    private var zoom = 1f; private var rest = 1f

    fun start(screen: Int) {
        wanted = true
        if (camera != null) { life.currentState = Lifecycle.State.RESUMED; return }
        if (starting) return
        starting = true
        val f = ProcessCameraProvider.getInstance(context)
        f.addListener({
            starting = false
            try { provider = f.get(); bind(screen); if (wanted) life.currentState = Lifecycle.State.RESUMED }
            catch (e: Exception) { camera = null; onProblem(if (provider?.hasBack() == false) "No camera was found on this device." else CAMERA_FAILED) }
        }, { main.post(it) })
    }
    private fun ProcessCameraProvider.hasBack() = try { hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) } catch (e: Exception) { false }

    private fun bind(screen: Int) {
        val shape = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val preview = Preview.Builder().setTargetRotation(screen).setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape)
            .setResolutionStrategy(ResolutionStrategy(android.util.Size(1440, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()).build()
        val photo = ImageCapture.Builder().setTargetRotation(screen).setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setFlashMode(ImageCapture.FLASH_MODE_OFF)
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape).build()).build()
        val sensor = provider!!.getCameraInfo(CameraSelector.DEFAULT_BACK_CAMERA).sensorRotationDegrees
        preview.setSurfaceProvider({ main.post(it) }) { r ->
            val degrees = when (screen) { Surface.ROTATION_90 -> 90; Surface.ROTATION_180 -> 180; Surface.ROTATION_270 -> 270; else -> 0 }
            finder.open(r.resolution.width, r.resolution.height, sensor, degrees) { s ->
                main.post { r.provideSurface(s, { main.post(it) }) { finder.close(s) } }
            }
        }
        provider!!.unbindAll()
        val c = provider!!.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, photo)
        c.cameraInfo.cameraState.observe(this) { s ->
            if (s.error != null) onProblem(CAMERA_FAILED) else if (s.type == CameraState.Type.OPEN) { onProblem(null); applyZoom() }
        }
        camera = c; capture = photo
    }

    // Lets go of the camera, but only once every photo that was asked for has arrived.
    fun stop() { wanted = false; settle() }
    private fun settle() { if (!wanted && busy == 0 && camera != null) life.currentState = Lifecycle.State.CREATED }

    fun zoomTo(z: Float) { zoom = z; applyZoom() }
    private fun applyZoom() {
        val c = camera ?: return
        val most = c.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
        val z = min(zoom, most); rest = zoom / z; finder.zoom = rest
        c.cameraControl.setZoomRatio(z)
    }

    // Takes one photo: `done` gets the square, upright, without film. It is called once, off the main
    // thread, and gets null only if there was no picture at all.
    fun take(W: Float, H: Float, done: (IntArray?) -> Unit) {
        val photo = capture ?: return done(null)
        busy++
        val lock = Any(); var spare: IntArray? = null; var spared = false; var failed = false; var over = false
        val digital = rest
        fun finish(px: IntArray?) {
            synchronized(lock) { if (over) return; over = true }
            main.post { busy--; settle() }
            worker.execute { done(px) }
        }
        // the picture in the viewfinder at this moment is used if the real photo doesn't come
        fun fallBack() { val go = synchronized(lock) { failed = true; spared }; if (go) finish(spare) }
        finder.grab { px -> val go = synchronized(lock) { spare = px; spared = true; failed }; if (go) finish(px) }
        main.postDelayed({ fallBack() }, 6000)
        try {
            photo.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val px = try { image.use { cut(it, W, H, digital) } } catch (e: Throwable) { null }
                    if (px != null) finish(px) else fallBack()
                }
                override fun onError(e: ImageCaptureException) = fallBack()
            })
        } catch (e: Exception) { fallBack() }
    }

    private fun cut(image: ImageProxy, W: Float, H: Float, digital: Float): IntArray {
        val b = image.planes[0].buffer; val bytes = ByteArray(b.remaining()); b.get(bytes)
        return cut(bytes, image.imageInfo.rotationDegrees, W, H, digital)
    }

    fun end() { life.currentState = if (life.currentState == Lifecycle.State.INITIALIZED) Lifecycle.State.CREATED else life.currentState; life.currentState = Lifecycle.State.DESTROYED; worker.shutdown() }
}

// The photo square out of a JPEG that still has to be turned upright.
fun cut(jpeg: ByteArray, degrees: Int, W: Float, H: Float, digital: Float): IntArray {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
    val across = degrees % 180 != 0
    val side = shot((if (across) o.outHeight else o.outWidth).toFloat(), (if (across) o.outWidth else o.outHeight).toFloat(), W, H, digital).w
    o.inJustDecodeBounds = false; o.inSampleSize = 1
    while (side / (o.inSampleSize * 2) >= PHOTO) o.inSampleSize *= 2
    val bmp = checkNotNull(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o))
    val w = if (across) bmp.height else bmp.width; val h = if (across) bmp.width else bmp.height
    val s = shot(w.toFloat(), h.toFloat(), W, H, digital)
    val n = s.w.roundToInt().coerceIn(SMALLEST, PHOTO)
    val m = Matrix().apply {
        postTranslate(-bmp.width / 2f, -bmp.height / 2f); postRotate(degrees.toFloat()); postTranslate(w / 2f, h / 2f)
        postTranslate(-s.x, -s.y); postScale(n / s.w, n / s.h)
    }
    val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
    Canvas(out).drawBitmap(bmp, m, Paint(Paint.FILTER_BITMAP_FLAG))
    bmp.recycle()
    return IntArray(n * n).also { out.getPixels(it, 0, n, 0, 0, n, n); out.recycle() }
}
