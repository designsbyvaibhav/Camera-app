// The camera screen: viewfinder, films, zoom and shutter.
import { FILMS, GRAIN, SQUARE_AT, FINDER, ZOOM, SWIPE, NAME_SHOWS, FLY, VOICE } from './settings.js';
import { expose, paint, bake, somewhere } from './film.js';
import { toast, untoast } from './toast.js';
import * as store from './store.js';
import * as camera from './camera.js';
import * as gallery from './gallery.js';
import * as voice from './voice.js';

const $ = id => document.getElementById(id), F = $('finder');
const still = matchMedia('(prefers-reduced-motion:reduce)');
const names = Object.keys(FILMS);
let film = names[0], peek = null, zoom = 1, recording = false;

/* ---------- messages on the glass ---------- */
let nameT;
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
  if (!camera.live() || recording || !W || !H) return; // while a voice is recorded, it stands still at the moment of the photo
  const w = Math.round(Math.sqrt(FINDER.pixels * W / H)), h = Math.round(w * H / W), c = crop();
  const t = performance.now();
  if (!still.matches && t - grainAt > GRAIN.moves) { grainAt = t; grainFrom = somewhere() }
  const show = (cv, k) => paint(cv, expose(c.full, w, h, k), k, { amount: FILMS[k].grain * GRAIN.finder, clump: 1, from: grainFrom });
  show($('scene'), film);
  if (peek) show($('peek'), peek);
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
  if (p) { problem = p; if (!inGallery()) toast(p, { stay: true }) }
  else if (problem) { problem = null; untoast() }
}
document.addEventListener('visibilitychange', () => { if (document.hidden) { endVoice(); camera.stop() } else { wake(); retry() } });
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

// Photos and voices that aren't in storage yet. They are kept and tried again until they are.
const unsaved = new Map();
async function save(thing, what) {
  const again = unsaved.has(thing); unsaved.set(thing, what);
  try { await store.add(thing, what); unsaved.delete(thing); store.protect() }
  catch { if (!again) toast('Not saved yet.\nKeep the app open.') }
}
const retry = () => { for (const [p, what] of unsaved) save(p, what) };
setInterval(retry, 5000);
addEventListener('beforeunload', e => { if (unsaved.size) e.preventDefault() });

// press and you're done: blink, click, saved. The photo waits in the gallery
function shoot() {
  if (!camera.live()) return void wake();
  if (recording) return;
  click(); navigator.vibrate?.(14);
  const now = new Date(), used = settling ?? film;
  const photo = { id: now.getTime() + '-' + Math.random().toString(36).slice(2, 10), t: now.getTime(), offset: now.getTimezoneOffset(), film: used, blob: bake(crop().shot, used) };
  save(photo, 'photos'); // handed to storage before anything else happens
  gallery.add(photo);
  $('flash').classList.remove('pop'); void $('flash').offsetWidth; $('flash').classList.add('pop');
  count();
  return photo;
}
const tap = () => { if (shoot()) away() };
function away() {
  $('open').classList.remove('got'); void $('open').offsetWidth; $('open').classList.add('got');
  if (!still.matches) fly();
}
function count() {
  const n = gallery.shots.length;
  $('open').ariaLabel = 'Open the gallery' + (n ? `, ${n} photo${n === 1 ? '' : 's'}` : '');
}
// a blank print shrinks into the gallery key
function fly() {
  const s = square(), b = $('phone').getBoundingClientRect(), f = F.getBoundingClientRect(), g = $('open').getBoundingClientRect(), y = $('fly');
  const w = s.n * .62, h = w * parseFloat(getComputedStyle($('fly')).getPropertyValue('--tall')), x0 = f.left - b.left + (s.W - w) / 2, y0 = f.top - b.top + s.fy + (s.n - h) / 2;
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

/* ---------- a tap takes a photo; held down, it takes the photo and then records until it is let go ---------- */
let pressed = null, holding = false, ending = null;
$('shut').onclick = e => { if (e.detail === 0) tap() }; // keyboard and screen reader
$('shut').onpointerdown = e => {
  if (e.button || pressed) return;
  $('shut').setPointerCapture(e.pointerId);
  pressed = { id: e.pointerId, timer: setTimeout(() => { pressed.timer = 0; const p = shoot(); if (p) listen(p) }, VOICE.hold) };
};
$('shut').onpointerup = $('shut').onpointercancel = e => {
  if (pressed?.id !== e.pointerId) return;
  const early = pressed.timer; clearTimeout(early); pressed = null;
  if (!early) return endVoice();
  const r = $('shut').getBoundingClientRect();
  if (e.type === 'pointerup' && e.clientX >= r.left && e.clientX <= r.right && e.clientY >= r.top && e.clientY <= r.bottom) tap();
};

const levels = []; let beats = 0, came = 0, gap = VOICE.beat, timers = [];
function record(on) {
  recording = on; $('phone').classList.toggle('rec', on); timers.forEach(clearInterval); timers = [];
  if (!on) return;
  let left = VOICE.most; levels.length = 0; came = 0; $('left').textContent = clock(left);
  timers = [
    setInterval(() => { left--; $('left').textContent = clock(left); if (left <= 0) endVoice() }, 1000),
    setInterval(() => { const t = performance.now(); if (came) gap = Math.min(120, Math.max(40, t - came)); came = t; levels.push(voice.level()); if (levels.length > 200) levels.shift() }, VOICE.beat),
  ];
  requestAnimationFrame(waves);
}
const clock = s => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
// White wave lines, one per level, travelling to the left
function waves(t) {
  const cv = $('waves'), k = devicePixelRatio || 1, W = cv.clientWidth, H = cv.clientHeight, c = cv.getContext('2d');
  if (cv.width !== Math.round(W * k) || cv.height !== Math.round(H * k)) { cv.width = Math.round(W * k); cv.height = Math.round(H * k) }
  c.setTransform(k, 0, 0, k, 0, 0); c.clearRect(0, 0, W, H); c.lineWidth = 3; c.lineCap = 'round'; c.strokeStyle = '#fff';
  const step = still.matches ? 1 : Math.max(0, Math.min(1, (t - came) / gap)), tall = Math.min(56, H * .625);
  for (let i = 0, x = W + 7 * (1 - step); x > 0; i++, x -= 7) {
    const h = 3 + (tall - 3) * (levels[levels.length - 1 - i] ?? 0);
    c.globalAlpha = Math.max(0, Math.min(1, Math.min(x, (W - x) * 2) / 26));
    c.beginPath(); c.moveTo(x, H / 2 - (h - 3) / 2); c.lineTo(x, H / 2 + (h - 3) / 2 + .01); c.stroke();
  }
  if (recording) requestAnimationFrame(waves);
}

async function listen(photo) {
  holding = photo.id; await ending;
  const known = voice.ready, t = performance.now();
  if (known && holding) record(true);
  try { await voice.open() } catch (e) {
    const was = recording; holding = false; record(false); away();
    return toast(e?.name === 'NotAllowedError' && !was ? 'Allow the microphone\nin your settings.' : 'Photo saved,\nbut not your voice.');
  }
  if (holding === photo.id) {
    record(true); navigator.vibrate?.(8);
    await new Promise(ok => setTimeout(ok, Math.max(0, VOICE.after - (performance.now() - t)))); // the shutter's click isn't part of the memory
    if (holding === photo.id) return void voice.record();
  }
  voice.stop(); if (!known) { away(); toast('Now hold and speak.', { glad: true }) } // the question got in the way
}
// Safe to call at any time
function endVoice() {
  if (!holding) return;
  const id = holding; holding = false; if (!recording) return; // it is still being asked for
  record(false); setTimeout(away, 180); // the print leaves when the voice is finished
  ending = voice.stop().then(blob => { if (blob) { navigator.vibrate?.(8); const v = gallery.speak(id, blob); save({ id, blob }, 'voices').then(() => v.words()) } }); // first of all it is stored
}

/* ---------- zoom: one step per press, keeps going while held ---------- */
let lv = 0, zr = 0, hold;
function zoomBy(d) {
  if (!camera.live() || recording) return;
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
  if (moving || settling || recording || e.button || !camera.live()) return;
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
$('open').onclick = () => { if (!recording) go(true) };
$('back').onclick = $('first').onclick = () => go(false);

let loaded = false;
async function load() {
  try {
    const have = new Set(gallery.shots.map(s => s.id)), [saved, spoken] = await Promise.all([store.all(), store.ids('voices').catch(() => [])]);
    if (loaded) return;
    loaded = true;
    for (const s of gallery.shots) have.add(s.id); // taken while loading
    gallery.known(spoken);
    saved.sort((a, b) => a.t - b.t);
    for (const p of saved) if (!have.has(p.id)) gallery.add(p);
    if (saved.length) store.protect();
    count(); if (inGallery()) gallery.draw();
  } catch { toast('Couldn’t open your photos.\nPlease open the app again.') }
}

ends(); go(false); load();
if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
