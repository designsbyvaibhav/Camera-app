// The gallery: Timeline and Cards. Photos develop here, and voices are heard here.
import { DEVELOP, LIFT, TILTS, DROPS } from './settings.js';
import { keep, keepPoster, poster } from './keep.js';
import { toast } from './toast.js';
import * as store from './store.js';
import * as pen from './pen.js';
import { wave, WAVES } from './voice.js';
import { hear } from './hear.js';

const $ = id => document.getElementById(id);
const still = matchMedia('(prefers-reduced-motion:reduce)');
export const shots = []; // newest first
const voices = new Map(); // by the photo's id
let view = 'time';
let up = null; // the photo that is up close, if any

// A photo keeps the date and time of the place it was taken, also after travelling. `when` is a
// Date whose local hours are the hours on the clock at that moment.
export function add(photo) {
  const here = new Date(photo.t).getTimezoneOffset();
  const s = { ...photo, when: new Date(photo.t + (here - (photo.offset ?? here)) * 60000), src: URL.createObjectURL(photo.blob) };
  delete s.blob;
  const i = shots.findIndex(x => x.t <= s.t);
  shots.splice(i < 0 ? shots.length : i, 0, s);
}

const time = t => t.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' }).toLowerCase().replace(/\s/g, ' ');
const month = t => t.toLocaleDateString('en-GB', { month: 'long', year: 'numeric' });
const date = t => t.toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year: 'numeric' });
const day = t => t.toDateString() === new Date().toDateString() ? 'Today' : t.toLocaleDateString('en-GB', { day: 'numeric', month: 'long' });
const el = (tag, cls = '', text = '') => { const e = document.createElement(tag); if (cls) e.className = cls; e.textContent = text; return e };
const icon = (paths, size, cls = '') => `<svg class="${cls}" width="${size}" height="${size}" viewBox="0 0 24 24" aria-hidden="true">${paths.map(d => `<path d="${d}"/>`).join('')}</svg>`;
const VOICE = ['M4 10.5v3M8 7.5v9M12 4.5v15M16 8.5v7M20 10.5v3'], PLAY = ['M8.5 5.5v13l10.5-6.5z'], PAUSE = ['M8.8 6v12', 'M15.2 6v12'];

/* ---------- voices ---------- */
// one per photo with a voice: the round key and the player on the Polaroid both work it
class Voice {
  constructor(id, blob) { this.id = id; this.blob = blob; this.at = 0; this.on = false }
  sound() { return this.found ??= (async () => this.blob ??= (await store.get('voices', this.id)).blob)().catch(e => { this.found = null; throw e }) }
  wave() { return this.drawn ??= this.sound().then(wave).then(w => this.shape = w).catch(() => { this.drawn = null; return null }) }
  // what it says, once the device could write it down
  words() {
    return this.said ??= Voice.ear = Promise.resolve(Voice.ear).then(async () => {
      const all = await store.get('words', this.id + store.WHOLE); if (all) return this.text = all.words;
      // these may not be whole: they can be used right away, but get another try
      const had = await store.get('words', this.id); if (had) this.text = had.words;
      const now = await hear(await this.sound()), count = t => t.split(' ').length;
      if (now) {
        if (!had || count(now.words) >= count(had.words)) this.text = now.words;
        store.add({ id: this.id + (now.whole ? store.WHOLE : ''), words: this.text }, 'words').catch(() => {});
        if (hung?.id === this.id) sheet(hung, this.text);
      } else if (!had) this.said = null;
      return this.text;
    }).catch(() => { this.said = null; return this.text ?? null });
  }
  async press() {
    if (this.on) return this.pause();
    for (const v of voices.values()) if (v !== this) v.pause(); // one at a time
    this.on = true; this.show();
    try {
      const [blob, w] = await Promise.all([this.sound(), this.wave()]); if (!this.on) return;
      const a = this.audio ??= Object.assign(new Audio(URL.createObjectURL(blob)), { preload: 'auto' });
      a.onended = () => { this.at = a.currentTime = 0; this.pause() };
      a.onpause = () => { if (!a.ended) this.pause() }; // something else, a call say, needs the sound
      await a.play(); if (!this.on) return a.pause();
      const step = () => { if (!this.on) return; const long = w?.seconds ?? a.duration; this.at = Number.isFinite(long) ? Math.min(1, a.currentTime / long) : 0; this.show(); requestAnimationFrame(step) };
      step();
    } catch (e) { if (e?.name !== 'AbortError') toast('Can’t play it. Try again.'); this.pause() }
  }
  pause() { if (!this.on) return; this.on = false; this.audio?.pause(); this.show() }
  show() {
    for (const p of document.querySelectorAll('.player')) if (p.voice === this) p.show();
    if (up?.id === this.id) playKey();
  }
}
const quiet = () => { for (const v of voices.values()) v.pause() };
export function known(ids) { for (const id of ids) if (!voices.has(id)) voices.set(id, new Voice(id)) }
export function speak(id, blob) { const v = new Voice(id, blob); voices.set(id, v); if (isOpen()) draw(); return v }

// The voice, drawn on the Polaroid with the same pen: play, one line for the sound, and the time
function player(s, w) {
  const v = voices.get(s.id), b = el('button', 'player'); b.voice = v;
  const weight = w * pen.part('--pen-width'), k = w * .052 / 24, wide = w * (1 - 2 * pen.part('--side') - .222), high = w * .012;
  b.innerHTML = `<svg viewBox="0 0 24 24" class="key"><path/></svg><svg class="wave" viewBox="0 0 ${wide} ${high}"><path/><path/></svg><span></span>`;
  const [key, rest, done] = b.querySelectorAll('path'), t = b.lastChild;
  let on = null;
  b.show = () => {
    if (on !== v.on) { on = v.on; key.setAttribute('d', pen.key(on, weight / k)); b.ariaLabel = on ? 'Pause your voice' : 'Play your voice' }
    rest.style.opacity = v.at ? .32 : 1; done.style.clipPath = `inset(-${w}px ${100 - v.at * 100}% -${w}px -${w}px)`; done.style.opacity = v.at ? 1 : 0;
    const sec = v.at ? Math.floor(v.shape?.seconds * v.at) : Math.round(v.shape?.seconds);
    t.textContent = v.shape ? `${Math.floor(sec / 60)}:${String(sec % 60).padStart(2, '0')}` : '';
  };
  // a voice that can't be read yet gets a calm line
  const draw = levels => { const d = pen.ink(pen.scribble(levels, wide, high, s.id), weight); rest.setAttribute('d', d); done.setAttribute('d', d) };
  draw(v.shape?.levels ?? Array(WAVES).fill(.25)); b.show();
  if (!v.shape) v.wave().then(w => { if (w) draw(w.levels); b.show() });
  b.onclick = e => { e.stopPropagation(); v.press() };
  return b;
}

/* ---------- a Polaroid ---------- */
// w: how wide it is. tiny: too small to write on. grow: starts as a tiny one and is lifted. plain: without its voice
function print(s, w, { tiny, grow, plain } = {}) {
  const e = el('div', 'print' + (tiny ? ' tiny' : '') + (grow ? ' grow' : '')), born = Date.now(), age = born - s.t, spoken = voices.has(s.id) && !plain;
  e.innerHTML = '<span class="pic"><img alt="" loading="lazy" decoding="async"><i></i></span>';
  e.style.setProperty('--w', w + 'px');
  const img = e.querySelector('img'); img.src = s.src;
  if (!tiny) e.append(el('b', '', date(s.when)), el('small', '', time(s.when)));
  if (spoken && (tiny || grow)) e.insertAdjacentHTML('beforeend', icon(VOICE, 13, 'has'));
  if (spoken && !tiny) { e.classList.add('voice'); e.append(player(s, w)) }
  const says = () => { img.alt = (e.classList.contains('dev') ? 'Photo still developing' : `Photo taken ${date(s.when)}, ${time(s.when)}`) + (voices.has(s.id) ? ', with your voice' : '') };
  // far in the future means the phone's clock was moved back since; don't make anyone wait for that
  if (age >= DEVELOP || age < -DEVELOP) { says(); return e }
  e.classList.add('dev'); says();
  e.style.setProperty('--d', DEVELOP + 'ms');
  e.style.setProperty('--l', -Math.max(0, age) + 'ms');
  // a pen draws a line around the photo; when it is back where it began, the photo is ready
  const side = pen.part('--side') * w, head = pen.part('--head') * w, out = Math.max(w * .021, 2.7);
  const line = pen.around(side - out, head - out, w - side + out, head + w - 2 * side + out, w, s.id);
  e.insertAdjacentHTML('beforeend', `<svg class="around" viewBox="0 0 ${w} ${w}" style="stroke-width:${Math.max(w * .0045, .95)}" aria-hidden="true"><path d="${line}"/><path d="${line}" pathLength="100"/></svg>`);
  e.tick = () => { if (DEVELOP - (Date.now() - s.t) <= 0) { e.classList.remove('dev'); says(); ready() } };
  // the animation clock can stand still while the phone sleeps, so put it right afterwards
  e.wake = () => { e.tick(); for (const a of e.getAnimations({ subtree: true })) if (a instanceof CSSAnimation) a.currentTime = Date.now() - born };
  return e;
}
function tappable(s, w, how) {
  const e = print(s, w, how), b = el('button', 'tap'), img = e.querySelector('img'); // the photo itself is its name
  b.append(e.querySelector('.pic')); e.prepend(b); b.onclick = () => lift(s); s.tap = b; s.w = w;
  return e;
}

const isOpen = () => $('phone').classList.contains('gal');
const developing = f => { if (isOpen()) for (const e of document.querySelectorAll('#gal .dev')) f(e) };
setInterval(() => developing(e => e.tick()), 500);
document.addEventListener('visibilitychange', () => { if (document.hidden) quiet(); else developing(e => e.wake()) });

const ACROSS = 4, EDGE = 22, CARD = 460;
let drawn = 0; // how wide the gallery was
function timeline() {
  const w = (drawn - 2 * EDGE) / ACROSS; let last = '', row;
  $('list').replaceChildren();
  shots.forEach(s => {
    const d = s.when.toDateString();
    if (d !== last) { last = d; row = el('ul'); $('list').append(el('h2', '', day(s.when)), row) }
    const li = s.row = el('li'); s.moved = ''; li.append(s.print = tappable(s, w, { tiny: true })); row.append(li);
  });
}
// out of sight, out of hearing
const watch = new IntersectionObserver(all => { for (const i of all) if (!i.isIntersecting) voices.get(i.target.dataset.id)?.pause() });
function cards() {
  const w = Math.min(CARD, drawn - 40); watch.disconnect();
  $('cards').replaceChildren(...shots.map(s => { const e = s.row = s.print = tappable(s, w); e.dataset.id = s.id; if (voices.has(s.id)) watch.observe(e); return e }));
}

export function draw() {
  const none = !shots.length;
  drawn = $('roll').clientWidth;
  $('list').hidden = none || view !== 'time';
  $('cards').hidden = none || view !== 'cards';
  $('views').hidden = none;
  $('empty').hidden = !none;
  $(view === 'time' ? 'cards' : 'list').replaceChildren();
  view === 'time' ? timeline() : cards();
  if (up) up.print.style.visibility = 'hidden';
  settle();
}

// rows grow and settle as they come up from the bottom; the month follows along
function settle() {
  if (!isOpen()) return;
  const R = $('roll'), H = R.clientHeight, top = R.scrollTop, n = shots.length, tiny = view === 'time';
  const at = shots.map(s => s.row?.offsetTop ?? 0);
  let cur = shots[0];
  shots.forEach((s, i) => { if (at[i] - top < (tiny ? 185 : 145)) cur = s });
  $('month').textContent = cur ? month(cur.when) : '';
  if (!tiny) return;
  shots.forEach((s, i) => {
    if (!s.print) return;
    const p = still.matches ? 1 : Math.max(0, Math.min(1, (H - at[i] + top) / (H * .22))), e = 1 - (1 - p) ** 3;
    const k = (n - 1 - i) % TILTS.length; // counted from the oldest, so a photo always lies the way it first landed
    const m = `translateY(${DROPS[k] + (1 - e) * 24}px) rotate(${TILTS[k] * (3 - 2 * e)}deg) scale(${.8 + .2 * e})`;
    if (m !== s.moved) s.print.style.transform = s.moved = m;
    s.print.style.willChange = Math.abs(at[i] - top - H / 2) < H ? 'transform' : '';
  });
}

let tick = 0;
$('roll').addEventListener('scroll', () => { tick ||= requestAnimationFrame(() => { tick = 0; settle() }) }, { passive: true });
new ResizeObserver(() => { if (isOpen() && !up && $('roll').clientWidth !== drawn) draw(); else settle() }).observe($('roll'));
$('views').onchange = e => { quiet(); view = e.target.value; $('roll').scrollTop = 0; draw() };

/* ---------- things on top of the gallery: the phone's back button takes them away one by one ---------- */
const layers = [];
function enter(close) { layers.push(close); history.pushState({ depth: layers.length }, '') }
addEventListener('popstate', () => {
  const d = history.state?.depth ?? 0;
  while (layers.length > d) layers.pop()();
  if (d > layers.length) history.replaceState({ depth: layers.length }, '');
});
// every way down goes through the back button's route, so the history stays in step
const leave = () => { if (layers.length && history.state?.depth === layers.length) history.back() };
document.onkeydown = e => { if (e.key === 'Escape' && layers.length) { e.preventDefault(); leave() } };
if (history.state?.depth) history.replaceState(null, ''); // left over from a reload

/* ---------- one Polaroid, up close: it lifts out of its place and goes back to it ---------- */
const big = $('big'), hold = $('hold');
let moving = null;

const TALL = () => pen.part('--head') + 1 - 2 * pen.part('--side') + pen.part('--strip');
function fits(s) {
  const p = getComputedStyle(big), px = side => parseFloat(p['padding' + side]), long = TALL() + (voices.has(s.id) ? pen.part('--player') : 0);
  return Math.min(pen.part('--widest'), big.clientWidth - px('Left') - px('Right'), (big.clientHeight - px('Top') - px('Bottom')) / long);
}
// where the small one lies, seen from the big one; both by the middle of the Polaroid without its player
function place() {
  const e = hold.firstChild, w = parseFloat(e.style.getPropertyValue('--w')), r = up.print.getBoundingClientRect(), b = big.getBoundingClientRect(), m = new DOMMatrix(getComputedStyle(up.print).transform);
  const y = view === 'time' ? r.y + r.height / 2 : r.y + up.w * TALL() / 2;
  return `translate(${r.x + r.width / 2 - b.x - hold.offsetLeft - w / 2}px,${y - b.y - hold.offsetTop - w * TALL() / 2}px) rotate(${Math.atan2(m.b, m.a)}rad) scale(${Math.hypot(m.a, m.b) * up.w / w})`;
}
const FLAT = 'translate(0px,0px) rotate(0rad) scale(1)';
function move(from, to, duration) {
  moving?.cancel();
  return moving = hold.animate([{ transform: from }, { transform: to }], { duration: still.matches ? 0 : duration, easing: 'cubic-bezier(.3,.85,.25,1)', fill: 'both' });
}
function hang(s) {
  const e = print(s, fits(s), { grow: view === 'time' });
  hold.replaceChildren(e); hold.classList.toggle('long', voices.has(s.id)); hold.style.setProperty('--w', e.style.getPropertyValue('--w'));
  return e;
}

async function lift(s) {
  if (up) return;
  up = s;
  const img = hang(s).querySelector('img');
  img.loading = 'eager';
  await img.decode().catch(() => {});
  if (up !== s) return;
  const v = voices.get(s.id);
  big.style.setProperty('--t', (still.matches ? 0 : LIFT.up) + 'ms');
  $('play').hidden = !v; if (v) { playKey(); v.words() }
  void big.offsetWidth; // so that the writing fades in
  big.classList.add('on'); $('roll').inert = $('bar').inert = true;
  s.print.style.visibility = 'hidden';
  move(place(), FLAT, LIFT.up);
  ready();
  $('close').focus({ preventScroll: true });
  enter(lower);
}

async function lower() {
  const s = up;
  if (!s) return;
  voices.get(s.id)?.pause();
  const now = getComputedStyle(hold).transform; // it may still be on its way up
  big.style.setProperty('--t', (still.matches ? 0 : LIFT.down) + 'ms');
  big.classList.remove('on');
  await move(now === 'none' ? FLAT : now, place(), LIFT.down).finished.catch(() => {});
  s.print.style.visibility = '';
  $('roll').inert = $('bar').inert = false;
  s.tap.focus({ preventScroll: true });
  hold.replaceChildren(); moving?.cancel(); moving = up = null;
  if ($('roll').clientWidth !== drawn) draw();
}
$('play').innerHTML += '<svg class="turn" viewBox="0 0 62 62" aria-hidden="true"><circle cx="31" cy="31" r="26" pathLength="100"/></svg>';
let playing = null;
function playKey() {
  const v = voices.get(up.id), b = $('play');
  if (playing !== v.on || !b.querySelector('.now')) { playing = v.on; b.querySelector('.now')?.remove(); b.insertAdjacentHTML('beforeend', icon(v.on ? PAUSE : PLAY, 24, 'now')); b.ariaLabel = v.on ? 'Pause your voice' : 'Play your voice' }
  b.querySelector('.turn').style.cssText = v.at ? `opacity:1;stroke-dasharray:${v.at * 100} 200` : '';
}
$('play').onclick = e => { e.stopPropagation(); if (up) voices.get(up.id)?.press() };

/* ---------- saving: a Polaroid can be saved to the phone once it has developed ---------- */
const finished = () => up && !hold.querySelector('.dev');
function ready() { if (up) $('save').setAttribute('aria-disabled', !finished()) }
let saving = false;
async function saved(what, f) {
  if (saving) return;
  saving = true;
  try { if (await f()) toast(what, { glad: true }) }
  catch { toast('Couldn’t save. Try again.') }
  saving = false;
}
const keepIt = s => saved('Saved to your downloads.', () => keep(s.src, s.when, date(s.when), time(s.when)));
$('save').onclick = e => {
  e.stopPropagation(); // don't put it down
  if (!up) return;
  if (!finished()) return toast('Still developing…');
  // A poster is only offered once there are words for it. Without them nobody hears about it, and save saves the Polaroid.
  const words = voices.get(up.id)?.text;
  if (!words) keepIt(up); else if ($('choice').classList.contains('on')) leave(); else choose(up, words);
};
function choose(s, words) {
  $('one').replaceChildren(print(s, 92, { plain: true }));
  $('two').replaceChildren(); poster(s.src, date(s.when), time(s.when), words, 368).then(cv => { cv.className = 'sheet'; $('two').replaceChildren(cv) });
  $('choice').classList.add('on'); enter(() => $('choice').classList.remove('on'));
  $('polaroid').onclick = e => { e.stopPropagation(); leave(); keepIt(s) };
  $('poster').onclick = e => { e.stopPropagation(); $('choice').classList.remove('on'); layers[layers.length - 1] = () => { voices.get(s.id)?.pause(); unhang() }; show(s, words) };
}
$('choice').onclick = e => e.stopPropagation();

// The poster, before it is saved. What was said is on it as it is; nobody can change it.
let hung = null; // the photo whose poster is shown
const unhang = () => { hung = null; $('proof').classList.remove('on'); $('sheet').replaceChildren(); big.append($('play')) };
function show(s, words) {
  voices.get(s.id)?.pause();
  $('proof').classList.add('on'); $('proof').append($('play'));
  hung = s; return sheet(s, words);
}
async function sheet(s, words) {
  $('keep').onclick = e => { e.stopPropagation(); saved('Your poster is saved.', () => keepPoster(s.src, s.when, date(s.when), time(s.when), words)) };
  const cv = await poster(s.src, date(s.when), time(s.when), words, 1240); if (hung !== s) return;
  cv.className = 'sheet'; cv.role = 'img'; cv.ariaLabel = 'Your poster: ' + words; $('sheet').replaceChildren(cv);
}
$('proof').onclick = e => e.stopPropagation(); $('leave').onclick = leave;

big.onclick = () => { if (big.classList.contains('on')) leave() }; // the close button, or anywhere else
new ResizeObserver(() => { if (up && big.classList.contains('on')) hang(up) }).observe(big);
