// The blue pen: lines drawn by hand, and handwriting on a canvas.

// always the same numbers for the same photo, so its lines look the same every time
export function dice(seed) {
  let a = 0; for (const c of String(seed)) a = Math.imul(a ^ c.charCodeAt(0), 2654435761) >>> 0;
  return () => { a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296 };
}

// curves: a start [x, y], then curves [x1, y1, x2, y2, x, y] from there on, as many points along them
function points([start, ...curves]) {
  const out = [start]; let [x0, y0] = start;
  for (const [a, b, c, d, x, y] of curves) {
    for (let i = 1; i <= 24; i++) { const t = i / 24, u = 1 - t; out.push([u ** 3 * x0 + 3 * u * u * t * a + 3 * u * t * t * c + t ** 3 * x, u ** 3 * y0 + 3 * u * u * t * b + 3 * u * t * t * d + t ** 3 * y]) }
    [x0, y0] = [x, y];
  }
  return out;
}
const f = v => v.toFixed(2);

// A line as the pen of the handwriting draws it: thin going up, heavier coming down, fading at both ends.
// Gives the outline, to be filled. weight: how thick it is on average, in px
export function ink(curves, weight) {
  const p = points(curves), long = [0];
  for (let i = 1; i < p.length; i++) long.push(long[i - 1] + Math.hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1]));
  const all = long.at(-1), n = Math.max(2, Math.floor(all / 1.5)), one = [], other = [];
  let press = -1, k = 1;
  for (let i = 0; i <= n; i++) {
    const d = all * i / n; while (k < p.length - 1 && long[k] < d) k++;
    const [ax, ay] = p[k - 1], [bx, by] = p[k], s = long[k] - long[k - 1] || 1, t = (d - long[k - 1]) / s, tx = (bx - ax) / s, ty = (by - ay) / s, x = ax + (bx - ax) * t, y = ay + (by - ay) * t;
    const now = .7 + .75 * (ty * .5 + .5); press = press < 0 ? now : press + (now - press) * .12;
    const w = weight / 2 * press * (.3 + .7 * Math.min(1, Math.min(d, all - d) / (weight * 5)));
    one.push([x - ty * w, y + tx * w]); other.push([x + ty * w, y - tx * w]);
  }
  return 'M' + [...one, ...other.reverse()].map(q => q.map(f).join(' ')).join('L') + 'Z';
}

// The keys of the player, on a 24 by 24 grid, leaning like the letters. Corners overshoot, as they do in a quick hand.
const PLAY = [[[7.5, 3.5], [11, 6.2, 15, 8.8, 19.5, 11.3], [14.5, 14.3, 9.5, 17.3, 4, 20.5]]];
const PAUSE = [[[9.5, 4], [8.5, 9.3, 7.2, 14.7, 5.5, 20.3]], [[18, 3.5], [17, 8.8, 15.7, 14.2, 14, 19.8]]];
export const key = (on, weight) => (on ? PAUSE : PLAY).map(c => ink(c, weight)).join('');

// One pen line that goes up and down with the sound, without lifting the pen. It leans like the letters
// and is never quite even; the same voice always gets the same line.
export function scribble(levels, w, h, seed) {
  const r = dice(seed), step = w / (levels.length + 1), mid = h / 2, out = [[0, mid]], lean = (x, y) => x - (y - mid) * .27;
  let x0 = 0, y0 = mid;
  for (let i = 0; i <= levels.length; i++) {
    const last = i === levels.length, x = step * (i + 1) + (last ? 0 : step * (r() - .5) * .3);
    const y = last ? mid : mid + (i % 2 ? 1 : -1) * h / 2 * (.35 + .65 * levels[i]) * (.82 + .18 * r());
    const c = (x - x0) * .42; out.push([lean(x0 + c, y0), y0, lean(x - c, y), y, lean(x, y), y]); x0 = x; y0 = y;
  }
  return out;
}

// The line around a photo that shows how far it has developed. a, b: its left and top; c, d: its right and bottom; w: the Polaroid's width
export function around(a, b, c, d, w, seed) {
  const r = dice(seed), off = k => (r() - .5) * w * k, out = [];
  let x0 = a, y0 = b; out.push([a - w * .004, b + off(.004)]);
  for (const [x, y] of [[c, b], [c, d], [a, d], [a, b - w * .008]]) {
    for (let i = 1; i <= 6; i++) { const t = i / 6, e = i === 6 ? 0 : .0045; out.push([x0 + (x - x0) * t + (y === y0 ? 0 : off(e)), y0 + (y - y0) * t + (x === x0 ? 0 : off(e))]) }
    x0 = x; y0 = y;
  }
  return 'M' + out.map(q => q.map(f).join(' ')).join('L');
}

/* ---------- handwriting on a canvas ---------- */
export const look = name => getComputedStyle(document.documentElement).getPropertyValue(name).trim();
export const part = name => parseFloat(look(name));
export const hand = size => `400 ${size}px ${look('--hand')}`;
export const ready = () => document.fonts.load(hand(20)).catch(() => {});
// how far the letters reach above and below their line, as parts of their size
export const REACH = { up: 959 / 1024, down: 407 / 1024 };

// one line, with its middle at x, y. space: extra room between the letters, as a part of their size
export function line(c, words, x, y, size, space = 0) {
  c.font = hand(size); c.textAlign = 'left'; c.textBaseline = 'alphabetic';
  const base = y + (REACH.up - REACH.down) / 2 * size, letters = space ? [...words] : [words], gap = space * size;
  let at = x - (letters.reduce((s, l) => s + c.measureText(l).width, 0) + gap * letters.length) / 2;
  for (const l of letters) { c.fillText(l, at, base); at += c.measureText(l).width + gap }
}

// breaks words into lines of at most `wide`; even: as equally long as they can be, without more lines
export function lines(c, words, wide, even) {
  const fill = most => words.split('\n').flatMap(p => {
    const out = ['']; for (const w of p.split(' ')) { const t = out.at(-1) ? out.at(-1) + ' ' + w : w; if (out.at(-1) && c.measureText(t).width > most) out.push(w); else out[out.length - 1] = t }
    return out;
  });
  const best = fill(wide); if (!even || best.length < 2) return best;
  let lo = 0, hi = wide; const longest = Math.max(...words.split(/\s/).map(w => c.measureText(w).width));
  while (hi - lo > 1) { const m = (lo + hi) / 2; if (m >= longest && fill(m).length <= best.length) hi = m; else lo = m }
  return fill(hi);
}
