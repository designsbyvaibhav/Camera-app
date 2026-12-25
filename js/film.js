// The film looks. The viewfinder and the saved photo go through the same code.
import { FILMS, PHOTO, S_CURVE } from './settings.js';

const luts = {};
for (const k in FILMS) {
  const { black, white } = FILMS[k];
  luts[k] = black.map((lo, c) => Uint8ClampedArray.from({ length: 256 }, (_, i) => {
    const x = i / 255, y = x * (1 - S_CURVE) + x * x * (3 - 2 * x) * S_CURVE;
    return lo + (white[c] - lo) * y;
  }));
}

// how far each pixel is into the dark edge; the same for every frame of one size
const edges = new WeakMap();
function edgeMap(cv, W, H) {
  let e = edges.get(cv);
  if (e?.W === W && e.H === H) return e.map;
  const map = new Float32Array(W * H);
  for (let y = 0, i = 0; y < H; y++) {
    const dy = y / H - .5;
    for (let x = 0; x < W; x++, i++) { const dx = x / W - .5, q = dx * dx + dy * dy; map[i] = q * q * 4 + q * .5 }
  }
  edges.set(cv, { W, H, map });
  return map;
}

// src: [element, x, y, width, height] of the part to draw
export function paint(cv, src, film, W, H, grain) {
  if (cv.width !== W || cv.height !== H) { cv.width = W; cv.height = H }
  const c = cv.getContext('2d', { willReadFrequently: true });
  c.drawImage(...src, 0, 0, W, H);
  const im = c.getImageData(0, 0, W, H), d = im.data, edge = edgeMap(cv, W, H);
  const { sat, edge: v, leak } = FILMS[film], [R, G, B] = luts[film];
  const tone = x => { x |= 0; return x < 0 ? 0 : x > 255 ? 255 : x };
  for (let i = 0, p = 0; i < d.length; i += 4, p++) {
    const r = d[i], g = d[i + 1], b = d[i + 2], l = r * .3 + g * .59 + b * .11;
    const k = 1 - v * edge[p], n = grain ? (Math.random() - .5) * grain : 0;
    d[i] = R[tone((l + (r - l) * sat) * k + n)];
    d[i + 1] = G[tone((l + (g - l) * sat) * k + n)];
    d[i + 2] = B[tone((l + (b - l) * sat) * k + n)];
  }
  c.putImageData(im, 0, 0);
  const g = c.createRadialGradient(W * .08, 0, 0, W * .08, 0, W * .75);
  g.addColorStop(0, leak); g.addColorStop(1, '#ffffff00');
  c.fillStyle = g; c.fillRect(0, 0, W, H);
}

// The finished photo as a JPEG. Deliberately synchronous: the photo has to be on its way to
// storage before the press handler returns, in case the phone is locked straight after.
const sheet = document.createElement('canvas');
export function bake(src, film) {
  paint(sheet, src, film, PHOTO.size, PHOTO.size, PHOTO.grain);
  const bytes = atob(sheet.toDataURL('image/jpeg', PHOTO.quality).split(',')[1]);
  return new Blob([Uint8Array.from(bytes, c => c.charCodeAt(0))], { type: 'image/jpeg' });
}
