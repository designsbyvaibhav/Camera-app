// Everything about behaviour that is likely to be tuned. Colours and sizes are in :root in styles.css.

// how long a photo takes to develop, in ms, counted from the moment it was taken
export const DEVELOP = 120000;

// every photo is saved at this size, whatever the phone
export const PHOTO = { size: 1080, quality: .88, grain: 12 };

// each film: saturation, faded blacks, tinted whites, edge darkening, light leak in the top left corner
export const FILMS = {
  Classic: { sat: .86, black: [34, 32, 40], white: [252, 246, 228], edge: .16, leak: '#ffd9a838' },
  Sunny: { sat: 1.02, black: [48, 28, 24], white: [255, 240, 200], edge: .12, leak: '#ffd9a838' },
  Cool: { sat: .74, black: [26, 38, 54], white: [236, 246, 244], edge: .16, leak: '#d8f0ff38' },
  Mono: { sat: 0, black: [32, 31, 33], white: [246, 245, 242], edge: .2, leak: '#ffffff30' },
};
export const S_CURVE = .45;

// A simple plastic lens, before the film look and the grain. Like grain, it is part of a photo for good.
// soft: how much of the fine detail is blurred (0 to 1); detail: how small the blur is, in lines across
// the photo; glow: how far light spills out of bright areas (0 to 1).
// The viewfinder is painted at fewer pixels, which softens it already, so it needs its own numbers to
// look the same as the photo. A test checks that they match.
export const LENS = { photo: { soft: .9, detail: 300 }, finder: { soft: .6, detail: 300 }, glow: .4 };

// Film grain, on top of the looks above. It becomes part of every photo for good, so a new strength
// only counts for photos taken after it. The viewfinder is shown smaller than the photo is saved, so it
// has its own number to look equally strong; there the grain moves every so many ms.
export const GRAIN = { photo: 26, finder: 20, moves: 80 };

// where the photo square sits in the leftover height of the viewfinder
export const SQUARE_AT = .42;
// the viewfinder is painted at about this many pixels, and at most once per this many ms
export const FINDER = { pixels: 300000, every: 30 };

export const ZOOM = { levels: [1, 1.25, 1.5, 2, 2.5, 3], glide: 200, repeat: 340 };
export const SWIPE = { confirm: 44, settle: 220 };
export const NAME_SHOWS = 1100;
export const TOAST_SHOWS = 4200;
export const FLY = { delay: 110, duration: 560 };

// tapping a Polaroid in the gallery: how long it takes to come up and to go back,
// and the widest it gets, in px (the space around it is on #big in styles.css)
export const LIFT = { up: 460, down: 360, widest: 620 };

// a copy saved to the phone: the timeline's Polaroid, in px at that size, then enlarged so the
// picture keeps all its pixels
export const COPY = { picture: 195, side: 13.5, strip: 49, text: 17, corner: 4, quality: .92 };

// the casual look of the timeline: resting tilt in degrees and sideways offset in px
export const TILTS = [-3, 2.5, -1.5, 3.5, -4, 2, -2.5, 3];
export const OFFSETS = [4, 26, 0, 18, 30, 6, 22, 10];
