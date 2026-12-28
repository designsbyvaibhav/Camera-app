// A message, written by hand at the top of the screen, as if someone writes it there for you. Red when something
// needs attention, blue for good news. It leaves by itself, unless told to stay.
import { NOTE_SHOWS } from './settings.js';
import { hand, lines, ready, REACH, look } from './pen.js';

const box = document.getElementById('toast'), says = box.firstElementChild, cv = box.lastElementChild;
const still = matchMedia('(prefers-reduced-motion:reduce)'), WET = 45;
let run = 0;

// For every dot of ink it is worked out when the pen gets there: the ink runs along the letters, one after the other.
function written(words, colour, wide) {
  const k = devicePixelRatio || 1, size = 16 * k, c = cv.getContext('2d', { willReadFrequently: true });
  c.font = hand(size); const rows = lines(c, words, wide * k, true), high = size * (REACH.up + REACH.down), edge = Math.round(size * .3);
  const w = cv.width = Math.round(wide * k), h = cv.height = Math.ceil(rows.length * high + 2 * edge);
  cv.style.width = w / k + 'px'; cv.style.height = h / k + 'px';
  Object.assign(c, { font: hand(size), textAlign: 'center', fillStyle: colour, strokeStyle: colour, lineWidth: .35 * k, lineJoin: 'round' });
  rows.forEach((t, i) => { const y = edge + i * high + REACH.up * size; c.fillText(t, w / 2, y); c.strokeText(t, w / 2, y) });
  const page = c.getImageData(0, 0, w, h), px = page.data, full = new Uint8Array(w * h), at = new Float32Array(w * h).fill(-1);
  for (let i = 0; i < full.length; i++) full[i] = px[i * 4 + 3];

  // the separate strokes: pieces of ink that hang together
  const queue = new Int32Array(w * h), seen = new Uint8Array(w * h), strokes = [];
  const spread = (from, fresh) => { // visits everything connected to a dot, nearest first
    let head = 0, tail = 0; queue[tail++] = from;
    while (head < tail) {
      const i = queue[head++], x = i % w, y = i / w | 0;
      for (let ny = Math.max(0, y - 1); ny <= Math.min(h - 1, y + 1); ny++) for (let nx = Math.max(0, x - 1); nx <= Math.min(w - 1, x + 1); nx++) { const n = ny * w + nx; if (full[n] && fresh(n, i)) queue[tail++] = n }
    }
    return tail;
  };
  for (let i = 0; i < full.length; i++) if (full[i] && !seen[i]) {
    seen[i] = 1; const n = spread(i, d => seen[d] ? false : (seen[d] = 1, true));
    let left = w, right = 0, sum = 0, best = Infinity, from = i;
    for (let j = 0; j < n; j++) { const d = queue[j], x = d % w, y = d / w | 0; left = Math.min(left, x); right = Math.max(right, x); sum += y; if (x + y * .6 < best) { best = x + y * .6; from = d } } // where a pen would start: at the top left
    strokes.push({ left, right, from, row: Math.floor((sum / n - edge) / high) });
  }
  strokes.sort((a, b) => a.row - b.row || a.left + a.right - b.left - b.right);

  // along each one, then on to the next, sooner if it is near
  let now = 0, pen = -1, row = 0;
  for (const s of strokes) {
    if (pen >= 0) now += s.row !== row ? size * 1.6 : size * .12 + Math.max(0, s.left - pen) * .9;
    let last = at[s.from] = now; spread(s.from, (d, near) => at[d] >= 0 ? false : (at[d] = at[near] + 1, last = Math.max(last, at[d]), true));
    now = last; pen = s.right; row = s.row;
  }
  // at an even speed, but nobody waits long for a message
  const pace = Math.min(1900, Math.max(500, words.length * 62)) / Math.max(1, now);
  return {
    takes: now * pace + WET,
    show(ms) { for (let i = 0; i < full.length; i++) if (full[i]) px[i * 4 + 3] = full[i] * Math.min(1, Math.max(0, (ms - at[i] * pace) / WET)); c.putImageData(page, 0, 0) },
  };
}

export async function toast(message, { stay, glad } = {}) {
  const me = ++run, light = document.getElementById('phone').classList.contains('gal');
  says.textContent = message;
  await ready(); if (me !== run) return;
  box.classList.toggle('light', light); box.classList.add('on'); document.getElementById('phone').classList.toggle('told', light);
  const w = written(message, look(light ? glad ? '--pen' : '--red' : glad ? '--pen-lit' : '--red-lit'), box.clientWidth - 48), t0 = performance.now();
  w.show(still.matches ? w.takes : 0);
  const step = t => {
    if (me !== run) return;
    const ms = still.matches ? w.takes : t - t0; w.show(ms);
    if (ms < w.takes) return void requestAnimationFrame(step);
    if (!stay) setTimeout(() => { if (me === run) untoast() }, NOTE_SHOWS);
  };
  requestAnimationFrame(step);
}
export function untoast() { run++; box.classList.remove('on'); document.getElementById('phone').classList.remove('told') }
