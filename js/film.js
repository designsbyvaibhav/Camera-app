// The film looks. The viewfinder and the saved photo go through the same code.
import { FILMS, GRAIN, PHOTO } from './settings.js';
import { STEPS } from './warm.js';

const luts = {};
for (const k in FILMS) {
  const { black, white, curve } = FILMS[k];
  if (!black) continue;
  luts[k] = black.map((lo, c) => Uint8ClampedArray.from({ length: 256 }, (_, i) => {
    const x = i / 255, y = x * (1 - curve) + x * x * (3 - 2 * x) * curve;
    return lo + (white[c] - lo) * y;
  }));
}

// kept per canvas: the picture being made, and how far each pixel is into the dark edge
const kept = new WeakMap();
function sheetFor(cv, c, W, H) {
  let k = kept.get(cv);
  if (k?.W === W && k.H === H) return k;
  const edge = new Float32Array(W * H);
  for (let y = 0, i = 0; y < H; y++) {
    const dy = y / H - .5;
    for (let x = 0; x < W; x++, i++) { const dx = x / W - .5, q = dx * dx + dy * dy; edge[i] = q * q * 4 + q * .5 }
  }
  kept.set(cv, k = { W, H, edge, im: c.createImageData(W, H) });
  return k;
}

// One big sheet of random grain. Every photo gets a different piece of it.
const SHEET = 1024, WRAP = SHEET - 1;
const grains = Float32Array.from({ length: SHEET * SHEET }, () => Math.random() + Math.random() + Math.random() - 1.5);
export const somewhere = () => Math.random() * SHEET * SHEET | 0;

// clump: how many pixels wide a grain is. It shows most in the middle tones, like on film; with a table, in the bright ones
function addGrain(d, W, H, table, { amount, clump, from }) {
  const fx = from & WRAP, fy = from >> 10;
  for (let y = 0, i = 0; y < H; y++) {
    const Y = y / clump, y0 = Y | 0, v = Y - y0, a = ((y0 + fy) & WRAP) << 10, b = ((y0 + fy + 1) & WRAP) << 10;
    for (let x = 0; x < W; x++, i += 4) {
      const X = x / clump, x0 = X | 0, u = X - x0, p = (x0 + fx) & WRAP, q = (p + 1) & WRAP;
      const n = (grains[a + p] * (1 - u) + grains[a + q] * u) * (1 - v) + (grains[b + p] * (1 - u) + grains[b + q] * u) * v;
      const l = (d[i] * .3 + d[i + 1] * .59 + d[i + 2] * .11) / 255, k = n * amount * (table ? l : .45 + 2.2 * l * (1 - l));
      d[i] += k; d[i + 1] += k; d[i + 2] += k;
    }
  }
}

// every colour becomes the one in the table, blended between its steps
const at = Float32Array.from({ length: 256 }, (_, i) => i / 255 * (STEPS - 1)), low = Uint8Array.from(at, v => Math.min(STEPS - 2, v | 0));
const part = at.map((v, i) => v - low[i]), UP = STEPS * 3, DEEP = STEPS * UP;
function look(s, d, t) {
  for (let i = 0; i < s.length; i += 4) {
    const r = s[i], g = s[i + 1], b = s[i + 2], x = part[r], y = part[g], z = part[b];
    let k = ((low[b] * STEPS + low[g]) * STEPS + low[r]) * 3;
    const X = 1 - x, Y = 1 - y, Z = 1 - z, a0 = X * Y * Z, a1 = x * Y * Z, a2 = X * y * Z, a3 = x * y * Z, a4 = X * Y * z, a5 = x * Y * z, a6 = X * y * z, a7 = x * y * z;
    for (let c = 0; c < 3; c++, k++)
      d[i + c] = t[k] * a0 + t[k + 3] * a1 + t[k + UP] * a2 + t[k + UP + 3] * a3 + t[k + DEEP] * a4 + t[k + DEEP + 3] * a5 + t[k + DEEP + UP] * a6 + t[k + DEEP + UP + 3] * a7;
    d[i + 3] = 255;
  }
}

const small = [0, 1, 2].map(() => document.createElement('canvas').getContext('2d'));
function shrink(c, from, w, h) {
  c.canvas.width = w = Math.max(1, Math.round(w)); c.canvas.height = h = Math.max(1, Math.round(h));
  c.imageSmoothingQuality = 'high'; c.drawImage(from, 0, 0, w, h);
  return c.canvas;
}
// Light spills out of the bright areas: shrink in steps to blur, keep mostly the bright parts, and lay that over.
function shine(c, W, H, glow) {
  if (!glow) return;
  const [a, b, g] = small, s = 27 / Math.min(W, H), t = shrink(b, shrink(a, c.canvas, W * s * 4, H * s * 4), W * s, H * s);
  b.globalCompositeOperation = 'multiply'; b.drawImage(t, 0, 0);
  c.save(); c.imageSmoothingQuality = 'high'; c.globalAlpha = glow; c.globalCompositeOperation = 'screen';
  c.drawImage(shrink(g, t, W * s * 4, H * s * 4), 0, 0, W, H);
  c.restore();
}

// What the camera sees, before the film: the pixels to paint from.
// src: [element, x, y, width, height] of the part to draw
const plate = document.createElement('canvas');
export function expose(src, W, H, film) {
  if (plate.width !== W || plate.height !== H) { plate.width = W; plate.height = H }
  const c = plate.getContext('2d', { willReadFrequently: true });
  c.imageSmoothingQuality = 'high';
  c.drawImage(...src, 0, 0, W, H);
  shine(c, W, H, FILMS[film].glow);
  return c.getImageData(0, 0, W, H);
}

// Puts one film look on what the lens saw. grain: {amount, clump, from}, and fine for the saved photo
export function paint(cv, seen, film, grain) {
  const { width: W, height: H, data: s } = seen;
  if (cv.width !== W || cv.height !== H) { cv.width = W; cv.height = H }
  const c = cv.getContext('2d', { willReadFrequently: true });
  const { edge, im } = sheetFor(cv, c, W, H), d = im.data, { table } = FILMS[film];
  if (table) { look(s, d, table); addGrain(d, W, H, true, grain); c.putImageData(im, 0, 0); return }
  const { sat, edge: v, leak } = FILMS[film], [R, G, B] = luts[film];
  const { amount, clump, from, fine = 0 } = grain;
  // in the viewfinder a grain is one pixel, which needs no blending and is quickest done right here
  const quick = clump === 1 ? amount / 255 : 0, fx = from & WRAP, fy = from >> 10;
  for (let y = 0, i = 0, p = 0; y < H; y++) {
    const row = ((y + fy) & WRAP) << 10;
    for (let x = 0; x < W; x++, i += 4, p++) {
      const r = s[i], g = s[i + 1], b = s[i + 2], l = r * .3 + g * .59 + b * .11;
      const k = 1 - v * edge[p], n = fine ? (Math.random() - .5) * fine : 0;
      let r1 = ((l + (r - l) * sat) * k + n) | 0, g1 = ((l + (g - l) * sat) * k + n) | 0, b1 = ((l + (b - l) * sat) * k + n) | 0;
      r1 = R[r1 < 0 ? 0 : r1 > 255 ? 255 : r1]; g1 = G[g1 < 0 ? 0 : g1 > 255 ? 255 : g1]; b1 = B[b1 < 0 ? 0 : b1 > 255 ? 255 : b1];
      const m = r1 * .3 + g1 * .59 + b1 * .11;
      const w = grains[row + ((x + fx) & WRAP)] * quick * (114.75 + 2.2 * m * (1 - m / 255));
      d[i] = r1 + w; d[i + 1] = g1 + w; d[i + 2] = b1 + w; d[i + 3] = 255;
    }
  }
  if (clump !== 1) addGrain(d, W, H, false, grain);
  c.putImageData(im, 0, 0);
  const g = c.createRadialGradient(W * .08, 0, 0, W * .08, 0, W * .75);
  g.addColorStop(0, leak); g.addColorStop(1, '#ffffff00');
  c.fillStyle = g; c.fillRect(0, 0, W, H);
}

// The finished photo as a JPEG. Deliberately synchronous: the photo has to be on its way to
// storage before the press handler returns, in case the phone is locked straight after.
const sheet = document.createElement('canvas');
export function bake(src, film) {
  const n = Math.min(PHOTO.most, Math.max(PHOTO.least, Math.round(src[3])));
  paint(sheet, expose(src, n, n, film), film, { amount: FILMS[film].grain, clump: n / GRAIN.grains, from: somewhere(), fine: PHOTO.fine });
  const bytes = atob(sheet.toDataURL('image/jpeg', PHOTO.quality).split(',')[1]);
  return new Blob([Uint8Array.from(bytes, c => c.charCodeAt(0))], { type: 'image/jpeg' });
}
