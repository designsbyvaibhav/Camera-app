// The film looks. The viewfinder and the saved photo go through the same code.
import { FILMS, GRAIN, PHOTO, S_CURVE } from './settings.js';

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

// One big sheet of random grain. Every photo gets a different piece of it.
const SHEET = 1024, WRAP = SHEET - 1;
const grains = Float32Array.from({ length: SHEET * SHEET }, () => Math.random() + Math.random() + Math.random() - 1.5);
export const somewhere = () => Math.random() * SHEET * SHEET | 0;

// clump: how many pixels wide a grain is. It shows most in the middle tones, like on film
function addGrain(d, W, H, amount, clump, from) {
  const fx = from & WRAP, fy = from >> 10;
  // in the viewfinder a grain is one pixel, which needs no blending and has to be quick
  if (clump === 1) {
    for (let y = 0, i = 0; y < H; y++) {
      const row = ((y + fy) & WRAP) << 10;
      for (let x = 0; x < W; x++, i += 4) {
        const r = d[i], g = d[i + 1], b = d[i + 2], l = (r * .3 + g * .59 + b * .11) / 255;
        const k = grains[row + ((x + fx) & WRAP)] * amount * (.45 + 2.2 * l * (1 - l));
        d[i] = r + k; d[i + 1] = g + k; d[i + 2] = b + k;
      }
    }
    return;
  }
  for (let y = 0, i = 0; y < H; y++) {
    const Y = y / clump, y0 = Y | 0, v = Y - y0, a = ((y0 + fy) & WRAP) << 10, b = ((y0 + fy + 1) & WRAP) << 10;
    for (let x = 0; x < W; x++, i += 4) {
      const X = x / clump, x0 = X | 0, u = X - x0, p = (x0 + fx) & WRAP, q = (p + 1) & WRAP;
      const n = (grains[a + p] * (1 - u) + grains[a + q] * u) * (1 - v) + (grains[b + p] * (1 - u) + grains[b + q] * u) * v;
      const l = (d[i] * .3 + d[i + 1] * .59 + d[i + 2] * .11) / 255, k = n * amount * (.45 + 2.2 * l * (1 - l));
      d[i] += k; d[i + 1] += k; d[i + 2] += k;
    }
  }
}

// grain: {amount, clump, from}, and fine for the saved photo
// src: [element, x, y, width, height] of the part to draw
export function paint(cv, src, film, W, H, grain) {
  if (cv.width !== W || cv.height !== H) { cv.width = W; cv.height = H }
  const c = cv.getContext('2d', { willReadFrequently: true });
  c.drawImage(...src, 0, 0, W, H);
  const im = c.getImageData(0, 0, W, H), d = im.data, edge = edgeMap(cv, W, H);
  const { sat, edge: v, leak } = FILMS[film], [R, G, B] = luts[film];
  const { amount, clump, from, fine } = grain;
  const tone = x => { x |= 0; return x < 0 ? 0 : x > 255 ? 255 : x };
  for (let i = 0, p = 0; i < d.length; i += 4, p++) {
    const r = d[i], g = d[i + 1], b = d[i + 2], l = r * .3 + g * .59 + b * .11;
    const k = 1 - v * edge[p], n = fine ? (Math.random() - .5) * fine : 0;
    d[i] = R[tone((l + (r - l) * sat) * k + n)];
    d[i + 1] = G[tone((l + (g - l) * sat) * k + n)];
    d[i + 2] = B[tone((l + (b - l) * sat) * k + n)];
  }
  addGrain(d, W, H, amount, clump, from);
  c.putImageData(im, 0, 0);
  const g = c.createRadialGradient(W * .08, 0, 0, W * .08, 0, W * .75);
  g.addColorStop(0, leak); g.addColorStop(1, '#ffffff00');
  c.fillStyle = g; c.fillRect(0, 0, W, H);
}

// The finished photo as a JPEG. Deliberately synchronous: the photo has to be on its way to
// storage before the press handler returns, in case the phone is locked straight after.
const sheet = document.createElement('canvas');
export function bake(src, film) {
  paint(sheet, src, film, PHOTO.size, PHOTO.size, { amount: GRAIN.photo, clump: PHOTO.size / 540, from: somewhere(), fine: PHOTO.grain });
  const bytes = atob(sheet.toDataURL('image/jpeg', PHOTO.quality).split(',')[1]);
  return new Blob([Uint8Array.from(bytes, c => c.charCodeAt(0))], { type: 'image/jpeg' });
}
