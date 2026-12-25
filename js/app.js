// The camera screen: viewfinder, films, zoom and shutter.
import { FILMS, GRAIN, LENS, SQUARE_AT, FINDER, ZOOM, SWIPE, NAME_SHOWS, TOAST_SHOWS, FLY } from './settings.js';
import { expose, paint, bake, somewhere } from './film.js';
import * as store from './store.js';
import * as camera from './camera.js';
import * as gallery from './gallery.js';

const $ = id => document.getElementById(id), F = $('finder');
const still = matchMedia('(prefers-reduced-motion:reduce)');
const names = Object.keys(FILMS);
let film = names[0], peek = null, zoom = 1;

/* ---------- messages on the glass ---------- */
let toastT, nameT;
function toast(m, stay) {
  $('toast').textContent = m; $('toast').classList.add('on'); clearTimeout(toastT);
  if (!stay) toastT = setTimeout(() => $('toast').classList.remove('on'), TOAST_SHOWS);
}
const untoast = () => { clearTimeout(toastT); $('toast').classList.remove('on') };
function label(k) {
  $('name').textContent = k; $('name').classList.add('on'); clearTimeout(nameT);
  nameT = setTimeout(() => $('name').classList.remove('on'), NAME_SHOWS);
}

/* ---------- viewfinder ---------- */
// the camera fills the top; the photo is the full-width square in it
function square() {
  const W = F.clientWidth, H = F.clientHeight, n = Math.min(W, H);
  return { W, H, n, fx: (W - n) / 2, fy: (H - n) * SQUARE_AT };
}
function crop() {
  const { W, H, n, fx, fy } = square(), v = camera.source(), w = v.videoWidth, h = v.videoHeight;
  const k = Math.min(w / W, h / H) / zoom, x = (w - W * k) / 2, y = (h - H * k) / 2;
  return { full: [v, x, y, W * k, H * k], shot: [v, x + fx * k, y + fy * k, n * k, n * k] };
}
function frame() {
  const s = square();
  $('sq').style.cssText = `left:${s.fx}px;top:${s.fy}px;width:${s.n}px;height:${s.n}px`;
  finder();
}
let grainFrom = somewhere(), grainAt = 0;
function finder() {
  const { W, H } = square();
  if (!camera.live() || !W || !H) return;
  const w = Math.round(Math.sqrt(FINDER.pixels * W / H)), h = Math.round(w * H / W), c = crop();
  const t = performance.now();
  if (!still.matches && t - grainAt > GRAIN.moves) { grainAt = t; grainFrom = somewhere() }
  const grain = { amount: GRAIN.finder, clump: 1, from: grainFrom };
  const seen = expose(c.full, w, h, LENS.finder);
  paint($('scene'), seen, film, grain);
  if (peek) paint($('peek'), seen, peek, grain);
}
const inGallery = () => $('phone').classList.contains('gal');
let lastF = 0, opened = false;
requestAnimationFrame(function loop(t) {
  if (camera.live() && !inGallery() && t - lastF > FINDER.every) {
    lastF = t; finder();
    if (!opened) { opened = true; label(film) }
  }
  requestAnimationFrame(loop);
});
new ResizeObserver(frame).observe(F);

let problem = null;
async function wake() {
  const p = await camera.start();
  if (p) { problem = p; if (!inGallery()) toast(p, true) }
  else if (problem) { problem = null; untoast() }
}
document.addEventListener('visibilitychange', () => { if (document.hidden) camera.stop(); else { wake(); retry() } });
navigator.permissions?.query({ name: 'camera' }).then(p => { p.onchange = () => { if (p.state === 'granted') wake() } }).catch(() => {});

/* ---------- shutter ---------- */
let ac;
// a small mechanical click
function click() {
  try {
    ac ??= new AudioContext(); if (ac.state !== 'running') ac.resume();
    const t = ac.currentTime;
    for (const [d, g, f] of [[0, .22, 2600], [.07, .14, 1700]]) {
      const n = ac.createBuffer(1, ac.sampleRate * .03, ac.sampleRate), a = n.getChannelData(0);
      for (let i = 0; i < a.length; i++) a[i] = (Math.random() * 2 - 1) * (1 - i / a.length) ** 6;
      const b = ac.createBufferSource(), q = ac.createBiquadFilter(), v = ac.createGain();
      b.buffer = n; q.type = 'bandpass'; q.frequency.value = f; q.Q.value = .8; v.gain.value = g;
      b.connect(q).connect(v).connect(ac.destination); b.start(t + d);
    }
  } catch {}
}

// Photos that aren't in storage yet. They are kept and tried again until they are.
const unsaved = new Set();
async function save(photo) {
  unsaved.add(photo);
  try { await store.add(photo); unsaved.delete(photo); store.protect() }
  catch { toast('That photo isn’t saved yet. Keep the app open while it tries again.') }
}
const retry = () => { for (const p of unsaved) save(p) };
setInterval(retry, 5000);
addEventListener('beforeunload', e => { if (unsaved.size) e.preventDefault() });

// press and you're done: blink, click, saved. The photo waits in the gallery
function shoot() {
  if (!camera.live()) return void wake();
  click(); navigator.vibrate?.(14);
  const now = new Date(), used = settling ?? film;
  const photo = { id: now.getTime() + '-' + Math.random().toString(36).slice(2, 10), t: now.getTime(), offset: now.getTimezoneOffset(), film: used, blob: bake(crop().shot, used) };
  save(photo); // handed to storage before anything else happens
  gallery.add(photo);
  for (const [id, c] of [['flash', 'pop'], ['open', 'got']]) { $(id).classList.remove(c); void $(id).offsetWidth; $(id).classList.add(c) }
  if (!still.matches) fly();
  count();
}
function count() {
  const n = gallery.shots.length;
  $('open').ariaLabel = 'Open the gallery' + (n ? `, ${n} photo${n === 1 ? '' : 's'}` : '');
}
// a blank print shrinks into the gallery key
function fly() {
  const s = square(), b = $('phone').getBoundingClientRect(), f = F.getBoundingClientRect(), g = $('open').getBoundingClientRect(), y = $('fly');
  const w = s.n * .62, h = w * 1.17, x0 = f.left - b.left + (s.W - w) / 2, y0 = f.top - b.top + s.fy + (s.n - h) / 2;
  const dx = g.left - b.left + g.width / 2 - x0 - w / 2, dy = g.top - b.top + g.height / 2 - y0 - h / 2, visibility = 'visible';
  y.style.cssText = `width:${w}px;height:${h}px;left:${x0}px;top:${y0}px`;
  y.getAnimations().forEach(a => a.cancel());
  y.animate([
    { visibility, transform: 'scale(1.06)', opacity: 0 },
    { visibility, transform: 'rotate(-2deg)', opacity: 1, offset: .25 },
    { visibility, transform: `translate(${dx}px,${dy}px) rotate(-6deg) scale(${26 / w})`, opacity: .9, offset: .96 },
    { visibility, transform: `translate(${dx}px,${dy}px) rotate(-6deg) scale(${20 / w})`, opacity: 0 },
  ], { ...FLY, easing: 'cubic-bezier(.45,0,.3,1)' });
}
$('shut').onclick = shoot;

/* ---------- zoom: one step per press, keeps going while held ---------- */
let lv = 0, zr = 0, hold;
function zoomBy(d) {
  if (!camera.live()) return;
  const to = Math.max(0, Math.min(ZOOM.levels.length - 1, lv + d));
  if (to !== lv) navigator.vibrate?.(6);
  lv = to;
  const a = zoom, b = ZOOM.levels[lv], t0 = performance.now();
  ends(); label(b + '×'); cancelAnimationFrame(zr);
  const f = t => {
    const k = still.matches ? 1 : Math.min(1, Math.max(0, (t - t0) / ZOOM.glide));
    zoom = a + (b - a) * (1 - (1 - k) ** 2); finder();
    if (k < 1) zr = requestAnimationFrame(f);
  };
  zr = requestAnimationFrame(f);
}
function ends() {
  $('in').setAttribute('aria-disabled', lv === ZOOM.levels.length - 1);
  $('out').setAttribute('aria-disabled', lv === 0);
}
for (const [id, d] of [['in', 1], ['out', -1]]) {
  const b = $(id), stop = () => clearInterval(hold);
  b.onclick = e => { if (e.detail === 0) zoomBy(d) }; // keyboard and screen reader
  b.onpointerdown = e => { if (e.button) return; zoomBy(d); stop(); hold = setInterval(() => zoomBy(d), ZOOM.repeat) };
  b.onpointerup = b.onpointerleave = b.onpointercancel = stop;
}
$('phone').oncontextmenu = e => e.preventDefault(); // holding a key is not a right click

/* ---------- films: the next one wipes in under the finger ---------- */
const NONE = 'inset(0 0 0 100%)';
let x0 = 0, dx = 0, finger = null, moving = false, settling = null;
$('films').innerHTML = names.map((k, i) => `<label><input type="radio" name="film" id="film-${k}" value="${k}" autocomplete="off"${i ? '' : ' checked'}><span>${k}</span></label>`).join('');
// the same change for keyboards and screen readers
$('films').onchange = e => { use(e.target.value); label(film) };
function use(k) {
  film = k; peek = settling = null; $('film-' + k).checked = true;
  $('peek').style.transition = 'none'; $('peek').style.clipPath = NONE; finder();
}
function clip(d, ms) {
  const p = Math.min(100, Math.abs(d) / F.clientWidth * 100);
  $('peek').style.transition = ms ? `clip-path ${ms}ms ease-out` : 'none';
  $('peek').style.clipPath = d < 0 ? `inset(0 0 0 ${100 - p}%)` : `inset(0 ${100 - p}% 0 0)`;
}
function move(d) {
  dx = d;
  const k = names[names.indexOf(film) + (dx < 0 ? 1 : -1)];
  if (!k || Math.abs(dx) < 4) { peek = null; clip(0); return }
  if (peek !== k) { peek = k; clip(dx); finder() }
  clip(dx); label(k);
}
function end(ok) {
  moving = false;
  if (!peek) return;
  const go = ok && Math.abs(dx) > SWIPE.confirm, to = go ? peek : film, ms = still.matches ? 0 : SWIPE.settle;
  settling = to; // a photo taken from here on uses this film
  clip(go ? Math.sign(dx) * F.clientWidth : Math.sign(dx) * .01, ms);
  if (go) navigator.vibrate?.(8);
  label(to);
  setTimeout(() => { if (settling === to) use(to) }, ms + 20);
}
F.onpointerdown = e => {
  if (moving || settling || e.button || !camera.live()) return;
  moving = true; dx = 0; x0 = e.clientX; finger = e.pointerId; F.setPointerCapture(e.pointerId);
};
F.onpointermove = e => { if (moving && e.pointerId === finger) move(e.clientX - x0) };
F.onpointerup = F.onpointercancel = e => { if (moving && e.pointerId === finger) end(e.type === 'pointerup') };

/* ---------- the only two places: camera and gallery ---------- */
function go(gal) {
  $('phone').classList.toggle('gal', gal); $('cam').inert = gal; $('gal').inert = !gal;
  if (gal) { untoast(); $('roll').scrollTop = 0; gallery.draw(); if (!loaded) load() }
  else wake();
}
$('open').onclick = () => go(true);
$('back').onclick = $('first').onclick = () => go(false);

let loaded = false;
async function load() {
  try {
    const have = new Set(gallery.shots.map(s => s.id)), saved = await store.all();
    if (loaded) return;
    loaded = true;
    for (const s of gallery.shots) have.add(s.id); // taken while loading
    saved.sort((a, b) => a.t - b.t);
    for (const p of saved) if (!have.has(p.id)) gallery.add(p);
    if (saved.length) store.protect();
    count(); if (inGallery()) gallery.draw();
  } catch { toast('Your photos couldn’t be opened just now. Close the app and open it again.') }
}

ends(); go(false); load();
if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
