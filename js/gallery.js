// The gallery: Timeline and Cards. Photos develop here.
import { DEVELOP, TILTS, OFFSETS } from './settings.js';

const $ = id => document.getElementById(id);
const still = matchMedia('(prefers-reduced-motion:reduce)');
export const shots = []; // newest first
let view = 'time';

// A photo keeps the date and time of the place it was taken, also after travelling. `when` is a
// Date whose local hours are the hours on the clock at that moment.
export function add(photo) {
  const here = new Date(photo.t).getTimezoneOffset();
  const s = { ...photo, when: new Date(photo.t + (here - (photo.offset ?? here)) * 60000), src: URL.createObjectURL(photo.blob) };
  delete s.blob;
  const i = shots.findIndex(x => x.t <= s.t);
  shots.splice(i < 0 ? shots.length : i, 0, s);
}

const time = t => t.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' }).toLowerCase();
const month = t => t.toLocaleDateString('en-GB', { month: 'long', year: 'numeric' });
const full = t => t.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' }) + ', ' + time(t);
const isToday = t => t.toDateString() === new Date().toDateString();
const weekday = t => isToday(t) ? 'Today' : t.toLocaleDateString('en-GB', { weekday: 'short' });
const el = (tag, cls = '', text = '') => { const e = document.createElement(tag); if (cls) e.className = cls; e.textContent = text; return e };

const RING = '<svg width="19" height="19" viewBox="0 0 20 20" aria-hidden="true"><circle class="ring0" cx="10" cy="10" r="8"/><circle class="ring1" cx="10" cy="10" r="8" pathLength="100" stroke-dasharray="100"/></svg><span></span>';

function print(s) {
  const e = el('div', 'print'), born = Date.now(), age = born - s.t;
  e.innerHTML = '<span class="pic"><img alt="" loading="lazy"><i></i></span><span class="ink"></span>';
  const img = e.querySelector('img'), k = e.querySelector('.ink');
  img.src = s.src;
  const done = () => { e.classList.remove('dev'); img.alt = 'Photo taken ' + full(s.when); k.textContent = time(s.when) };
  // far in the future means the phone's clock was moved back since; don't make anyone wait for that
  if (age >= DEVELOP || age < -DEVELOP) { done(); return e }
  e.classList.add('dev');
  e.style.setProperty('--d', DEVELOP + 'ms');
  e.style.setProperty('--w', -Math.max(0, age) + 'ms');
  img.alt = 'Photo still developing';
  k.innerHTML = RING;
  const ring = k.querySelector('.ring1');
  e.tick = () => {
    const left = Math.min(DEVELOP, DEVELOP - (Date.now() - s.t));
    if (left <= 0) return done();
    ring.style.strokeDashoffset = 100 * left / DEVELOP;
    const c = Math.ceil(left / 1000);
    k.lastChild.textContent = c > 60 ? Math.ceil(c / 60) + ' min left' : c > 10 ? Math.ceil(c / 10) * 10 + ' sec left' : 'Almost there';
  };
  // the animation clock can stand still while the phone sleeps, so put it right afterwards
  e.wake = () => { e.tick(); for (const a of e.querySelector('.pic').getAnimations({ subtree: true })) a.currentTime = Date.now() - born };
  e.tick();
  return e;
}

const isOpen = () => $('phone').classList.contains('gal');
const developing = f => { if (isOpen()) for (const e of document.querySelectorAll('#gal .dev')) f(e) };
setInterval(() => developing(e => e.tick()), 1000);
document.addEventListener('visibilitychange', () => { if (!document.hidden) developing(e => e.wake()) });

function timeline() {
  let last = '';
  $('list').replaceChildren(...shots.map(s => {
    const li = el('li'), day = s.when.toDateString();
    if (day !== last) {
      li.className = 'day';
      const d = el('div', 'date' + (isToday(s.when) ? ' now' : ''), s.when.getDate());
      d.append(el('small', '', weekday(s.when)));
      li.append(d); last = day;
    }
    s.row = li; s.moved = ''; li.append(s.print = print(s));
    return li;
  }));
}

function cards() {
  $('cards').replaceChildren(...shots.map(s => {
    const c = s.row = el('article', 'card'), d = el('div', isToday(s.when) ? 'now' : ''), h = el('div', 'shelf');
    d.append(el('b', '', s.when.getDate()), el('span', 'wd', weekday(s.when)));
    h.append(print(s)); c.append(d, h);
    return c;
  }));
}

export function draw() {
  const none = !shots.length;
  $('list').hidden = none || view !== 'time';
  $('cards').hidden = none || view !== 'cards';
  $('views').hidden = none;
  $('empty').hidden = !none;
  $(view === 'time' ? 'cards' : 'list').replaceChildren();
  view === 'time' ? timeline() : cards();
  settle();
}

// photos grow and straighten as they scroll up; the month follows along
function settle() {
  if (!isOpen()) return;
  const R = $('roll'), H = R.clientHeight, top = R.scrollTop, n = shots.length;
  const at = shots.map(s => s.row?.offsetTop ?? 0);
  let cur = shots[0];
  shots.forEach((s, i) => { if (at[i] - top < 150) cur = s });
  $('month').textContent = cur ? month(cur.when) : '';
  if (view !== 'time') return;
  shots.forEach((s, i) => {
    if (!s.print) return;
    let e = 1;
    if (!still.matches) { const p = Math.max(0, Math.min(1, (H - at[i] - 44 + top) / (H * .42))); e = 1 - (1 - p) ** 3 }
    // counted from the oldest, so a photo always lies the way it first landed
    const d = i % 2 ? 1 : -1, k = (n - 1 - i) % TILTS.length;
    const m = `translate(${OFFSETS[k] * .8 + (1 - e) * d * 30}px,${(1 - e) * 50}px) rotate(${TILTS[k] + (1 - e) * d * 10}deg) scale(${.6 + .4 * e})`;
    if (m !== s.moved) s.print.style.transform = s.moved = m;
    s.print.style.willChange = Math.abs(at[i] - top - H / 2) < H * 1.5 ? 'transform' : '';
  });
}

let tick = 0;
$('roll').addEventListener('scroll', () => { tick ||= requestAnimationFrame(() => { tick = 0; settle() }) }, { passive: true });
new ResizeObserver(settle).observe($('roll'));
$('views').onchange = e => { view = e.target.value; $('roll').scrollTop = 0; draw() };
