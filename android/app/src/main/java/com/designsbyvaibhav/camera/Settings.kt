package com.designsbyvaibhav.camera

import androidx.compose.ui.graphics.Color

// Everything that is likely to be tuned: colours, sizes, timings and film looks. Sizes are in dp.
// Most numbers match js/settings.js and styles.css of the web version, except that photos here are
// sharper and have less grain (decided after trying it on a phone).

const val DEVELOP = 90_000L // how long a photo develops, in ms, from the moment it was taken
const val PHOTO = 2160 // photos are saved at up to this size, and never enlarged beyond what the camera saw
const val SMALLEST = 1080 // or this, when the camera gives less
const val QUALITY = 95
const val SQUARE_AT = .42f // where the photo square sits in the leftover height of the viewfinder

// Colours are 0..255. edge: darkening towards the edges. leak: light in the top left corner, and how
// much of it. curve: contrast, 0 to 1. glow: how far light spills out of bright areas. grain: how strong.
// table: a film can also be a table of colours (see Warm.kt), which replaces all of these but glow and grain;
// its grain grows with the brightness. The app opens with the first film.
class Film(val name: String, val sat: Float, val black: FloatArray, val white: FloatArray, val edge: Float, val leak: FloatArray, val leakAlpha: Float = 56 / 255f, val curve: Float = .45f,
    val glow: Float = GLOW, val grain: Float = GRAIN, val table: ByteArray? = null)

private fun rgb(r: Int, g: Int, b: Int) = floatArrayOf(r.toFloat(), g.toFloat(), b.toFloat())
val FILMS = listOf(
    Film("Mono", 0f, rgb(14, 14, 15), rgb(252, 251, 249), .2f, rgb(255, 255, 255), 28 / 255f, .85f),
    Film("Warm", 1f, rgb(0, 0, 0), rgb(255, 255, 255), 0f, rgb(255, 255, 255), 0f, 0f, glow = 0f, grain = 12f, table = WARM),
)

const val GLOW = .2f // how far light spills out of bright areas
const val GRAIN = 9f // film grain, unless the film has its own, and how many grains fit across the photo
const val GRAINS = 1080
const val FINE = 4f // very fine noise, in the saved photo only
const val GRAIN_MOVES = 80L // the grain in the viewfinder moves every so many ms

// Holding the shutter takes the photo and records a voice with it. All in ms.
const val HINT = "Hold to record a voice note" // above the shutter
const val HINT_SIZE = 12
const val VOICE_HOLD = 350L // held this long, it is no longer a tap
const val VOICE_AFTER = 150L // recording starts this long after the click
const val VOICE_LEAST = 700L // anything shorter was a slow tap, not a voice
const val VOICE_MOST = 20 // in seconds
const val HEAR_LEAST = 15_000L // the phone gets this long to write down what was said,
const val HEAR_TIMES = 2 // plus this many times as long as the voice itself
const val HEAR_PAUSE = 400 // a pause between sentences is at least this long
const val VOICE_BEAT = 60L // a new wave line every so many ms
const val VOICE_OPEN = 750 // the shutter turning red, growing to both sides, and then showing the waves
const val VOICE_CLOSE = 500 // and back

val ZOOMS = floatArrayOf(1f, 1.25f, 1.5f, 2f, 2.5f, 3f)
const val ZOOM_GLIDE = 200
const val ZOOM_REPEAT = 340L
const val SWIPE_CONFIRM = 44f
const val SWIPE_SETTLE = 220
const val NAME_SHOWS = 1100L
const val NOTE_SHOWS = 2800L // how long a message stays once it is written
const val SLIDE = 550 // between camera and gallery
const val LIFT_UP = 460
const val LIFT_DOWN = 360
// A Polaroid, measured from a photo of a real one (REF-009 in docs/plan.md), as parts of its width.
const val SIDE = .072f; const val HEAD = .092f; const val STRIP = .31f // the white around the picture
const val TALL = HEAD + 1 - 2 * SIDE + STRIP
const val DATE_SIZE = .06f; const val TIME_SIZE = .05f; const val TIME_SPACE = .07f // spaced, or the thin colon gets lost
const val DATE_AT = .4f; const val TIME_AT = .66f // how far down the strip
const val PLAYER = .13f // up close, a Polaroid with a voice is this much longer, for the player
const val PLAYER_AT = TALL + .015f // the middle of the player, from the top
const val SWING = .012f // from the top of the wave to the bottom: a gentle one
const val PEN_WIDTH = .0031f // the lines of the player, as heavy as those of the date
const val FRAME_CORNER = .8f // cut straight
const val TAB_CORNER = 4f // the choice between Polaroid and poster: almost straight, to go with them

const val WIDEST = 620f // the widest a Polaroid gets up close

const val CARD = 460f // the widest a Polaroid gets in Cards
const val ACROSS = 4; const val EDGE = 22f // Polaroids in a row of the timeline, and the space beside them
val TILTS = floatArrayOf(-1.5f, 2.5f, .8f, -3f, 2f, -1f, 3f); val DROPS = floatArrayOf(0f, 2f, -2f, 1f, 3f, -1f, 2f)

val INK = Color(0xFF2A2A2F)
val MUTE = Color(0xFF6F6F78)
val RED = Color(0xFFC3272E); val RED_LIT = Color(0xFFFF7468) // the ink of messages, on light and on dark
val PEN_LIT = Color(0xFFA9BCFF)
val PAPER = Color(0xFFF7F6F3)
val PEN = Color(0xFF23408F) // the handwriting on a Polaroid
val HOT = Color(0xFFD5342A)
val CLAY = Color(0xFFECECF0)
val DIM = Color(0xA30B0B0D)
val VEIL = Color(0xF5E9EAEF)
val UNDEVELOPED = Color(0xFF3D4247)
val WASH = Color(0xFF8B8A76)
