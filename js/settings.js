// Everything about behaviour that is likely to be tuned. Colours, sizes and the proportions of a Polaroid
// are in :root in styles.css. Most numbers are the same as in Settings.kt of the Android app.
import { WARM } from './warm.js';

// how long a photo takes to develop, in ms, counted from the moment it was taken
export const DEVELOP = 90000;

// photos are saved at up to this size, and never enlarged beyond what the camera saw, unless that is less than `least`
export const PHOTO = { most: 1440, least: 1080, quality: .92, fine: 4 };

// Each film: saturation, faded blacks, tinted whites, edge darkening, light leak in the top left corner,
// contrast (0 to 1), how far light spills out of bright areas, and grain. A film can also be a table of
// colours (js/warm.js), which replaces all of these but glow and grain; its grain grows with the brightness.
// The app opens with the first film.
export const FILMS = {
  Mono: { sat: 0, black: [14, 14, 15], white: [252, 251, 249], edge: .2, leak: '#ffffff1c', curve: .85, glow: .2, grain: 9 },
  Warm: { table: WARM, glow: 0, grain: 12 },
};

// Film grain becomes part of every photo for good. grains: how many fit across a photo. The viewfinder is
// painted smaller than the photo is saved, so its grain is made this much stronger to look equally strong;
// there it moves every so many ms.
export const GRAIN = { grains: 1080, finder: 1.05, moves: 80 };

// where the photo square sits in the leftover height of the viewfinder
export const SQUARE_AT = .42;
// the viewfinder is painted at about this many pixels, and at most once per this many ms
export const FINDER = { pixels: 300000, every: 30 };

// Holding the shutter takes the photo and records a voice with it. hold: held this long, it is no longer a tap;
// after: recording starts this long after the click; least: anything shorter was a slow tap; beat: a new wave
// line every so many ms; all in ms. most: in seconds. hear: how long the device gets to write down what
// was said, plus twice as long as the voice itself.
export const VOICE = { hold: 350, after: 150, least: 700, most: 20, beat: 60, hear: 15000 };
export const WORDS_MOST = 1500;

export const ZOOM = { levels: [1, 1.25, 1.5, 2, 2.5, 3], glide: 200, repeat: 340 };
export const SWIPE = { confirm: 44, settle: 220 };
export const NAME_SHOWS = 1100;
export const NOTE_SHOWS = 2800; // how long a message stays once it is written
export const FLY = { delay: 110, duration: 560 };

// tapping a Polaroid in the gallery: how long it takes to come up and to go back
export const LIFT = { up: 460, down: 360 };

// a poster is A4 with 300 dots per inch
export const A4 = 2480;
export const QUALITY = .92;

// the casual look of the timeline: resting tilt in degrees and how much lower each one lies, in px
export const TILTS = [-1.5, 2.5, .8, -3, 2, -1, 3];
export const DROPS = [0, 2, -2, 1, 3, -1, 2];
