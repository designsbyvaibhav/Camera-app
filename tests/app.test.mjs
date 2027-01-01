// End-to-end checks in Chromium with a fake camera: node --test tests/*.mjs
import { describe, test as check, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { mkdtemp, readFile, readdir } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { serve } from '../serve.mjs';
const { chromium } = createRequire(import.meta.url)('playwright');

let URL_;
const opened = [];
const test = (name, f) => check(name, { timeout: 40000 }, f);
const PHONE = { viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true };
let server;
before(async () => { server = await serve(0); URL_ = `http://localhost:${server.address().port}/` });
after(async () => { await Promise.all(opened.map(c => c.close().catch(() => {}))); server.close(); server.closeAllConnections() });

const launch = async (opts = {}, dir) => {
  dir ??= await mkdtemp(join(tmpdir(), 'camera-app-'));
  const c = await chromium.launchPersistentContext(dir, {
    ...PHONE, permissions: ['camera'],
    args: ['--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream'],
    ...opts,
  });
  opened.push(c);
  const p = c.pages()[0] ?? await c.newPage();
  const errors = []; p.on('pageerror', e => errors.push(e)); p.on('console', m => { if (m.type() === 'error') errors.push(m.text()) });
  // headless Chromium can't show the question, so answer it the way a refusal does
  if (opts.deny) await p.addInitScript(() => { navigator.mediaDevices.getUserMedia = async () => { throw new DOMException('Permission denied', 'NotAllowedError') } });
  // this Chromium has no speech service, and crashes when it is asked about it
  await p.addInitScript(() => { delete window.SpeechRecognition?.available; delete window.webkitSpeechRecognition?.available });
  if (opts.init) await p.addInitScript(opts.init);
  await p.goto(URL_);
  return { c, p, dir, errors };
};
// a finger on the shutter for so many ms
const holdShutter = async (p, ms) => { const b = await p.locator('#shut').boundingBox(); await p.mouse.move(b.x + b.width / 2, b.y + b.height / 2); await p.mouse.down(); await p.waitForTimeout(ms); await p.mouse.up() };
const voices = p => p.evaluate(async () => { const s = await import('./js/store.js'); return (await s.all('voices')).map(v => ({ id: v.id, size: v.blob.size })) });
const BOTH = { permissions: ['camera', 'microphone'] };
const ready = p => p.waitForFunction(() => document.getElementById('scene').width > 300);
const stored = p => p.evaluate(async () => {
  const s = await import('./js/store.js'), all = await s.all();
  return Promise.all(all.map(async x => { const b = await createImageBitmap(x.blob); return { t: x.t, film: x.film, w: b.width, h: b.height, type: x.blob.type } }));
});
const swipe = async (p, d) => { await p.mouse.move(195, 250); await p.mouse.down(); await p.mouse.move(195 + d / 2, 250); await p.mouse.move(195 + d, 250); await p.mouse.up(); await p.waitForTimeout(300) };
const film = p => p.evaluate(() => document.querySelector('[name=film]:checked').value);

// each test has its own browser, so they can run side by side
describe('app', { concurrency: 3 }, () => {

test('opens on the camera, shows the film name once, gallery starts with one empty Polaroid', async () => {
  const { c, p, errors } = await launch(); await ready(p);
  assert.equal(await p.textContent('#name'), 'Mono');
  await p.waitForFunction(() => !document.querySelector('#name.on'));
  await p.click('#open');
  await p.waitForSelector('#empty'); assert.ok(!await p.isVisible('#views'));
  await p.waitForTimeout(700); await p.click('#first');
  assert.equal(await p.evaluate(() => document.querySelector('.gal')), null);
  assert.deepEqual(errors, []); await c.close();
});

test('several quick shots are all saved as 1080 squares and survive a restart', async () => {
  let { c, p, dir, errors } = await launch(); await ready(p);
  await p.evaluate(() => { for (let i = 0; i < 5; i++) document.getElementById('shut').click() });
  await p.waitForTimeout(300);
  let all = await stored(p);
  assert.equal(all.length, 5);
  for (const s of all) assert.deepEqual([s.w, s.h, s.type], [1080, 1080, 'image/jpeg']);
  assert.deepEqual(errors, []); await c.close();
  ({ c, p } = await launch({}, dir)); await ready(p);
  assert.equal((await stored(p)).length, 5);
  await p.click('#open'); assert.equal(await p.locator('#list .print').count(), 5);
  assert.deepEqual(await p.locator('#list h2').allTextContents(), ['Today']);
  await c.close();
});

test('a photo is kept when the page goes away in the same moment as the press', async () => {
  const { c, p } = await launch(); await ready(p);
  for (let i = 1; i <= 5; i++) {
    await p.evaluate(() => { document.getElementById('shut').click(); location.href = 'about:blank' }).catch(() => {});
    await p.waitForURL('about:blank'); await p.goto(URL_); await ready(p);
    assert.equal((await stored(p)).length, i);
  }
  await c.close();
});

test('films: swipe left for next, right for previous, short swipes do nothing, stops at the ends', async () => {
  const { c, p } = await launch(); await ready(p);
  assert.deepEqual(await p.evaluate(() => [...document.querySelectorAll('[name=film]')].map(f => f.value)), ['Mono', 'Warm']);
  await swipe(p, 100); assert.equal(await film(p), 'Mono');
  await swipe(p, -40); assert.equal(await film(p), 'Mono');
  for (const f of ['Warm', 'Warm']) { await swipe(p, -100); assert.equal(await film(p), f) }
  await p.click('#shut'); await p.waitForTimeout(200);
  assert.equal((await stored(p))[0].film, 'Warm');
  // the shutter works while the new film is still sliding in, and uses it
  await p.mouse.move(195, 250); await p.mouse.down(); await p.mouse.move(295, 250); await p.mouse.up();
  await p.evaluate(() => document.getElementById('shut').click()); await p.waitForTimeout(300);
  assert.equal((await stored(p)).sort((a, b) => b.t - a.t)[0].film, 'Mono');
  await c.close();
});

test('zoom steps, holding keeps going, stops at 3', async () => {
  const { c, p } = await launch(); await ready(p);
  await p.click('#in'); assert.equal(await p.textContent('#name'), '1.25×');
  await p.hover('#in'); await p.mouse.down(); await p.waitForTimeout(1900); await p.mouse.up();
  assert.equal(await p.textContent('#name'), '3×');
  assert.equal(await p.getAttribute('#in', 'aria-disabled'), 'true');
  await c.close();
});

test('developing is counted from the shot, also while the app is closed', async () => {
  const { c, p } = await launch(); await ready(p);
  await p.evaluate(async () => {
    const s = await import('./js/store.js'), cv = document.createElement('canvas'); cv.width = cv.height = 8;
    const blob = await new Promise(r => cv.toBlob(r, 'image/jpeg'));
    for (const [id, ago] of [['a', 3], ['b', 63], ['c', 83], ['d', 95], ['e', 3600]]) await s.add({ id, t: Date.now() - ago * 1000, film: 'Classic', offset: 0, blob });
  });
  await p.reload(); await ready(p); await p.click('#open');
  const alts = await p.locator('#list img').evaluateAll(a => a.map(i => i.alt));
  assert.deepEqual(alts.map(a => a === 'Photo still developing'), [true, true, true, false, false]); assert.match(alts[4], /^Photo taken \d+ \w+ \d{4}, \d+:\d\d [ap]m$/);
  // the pen is as far around the photo as it has developed
  const pen = () => p.locator('#list .dev .around path:last-child').evaluateAll(a => a.map(e => 100 - parseFloat(getComputedStyle(e).strokeDashoffset)));
  const at = await pen(); [5, 65, 85].forEach((sec, i) => assert.ok(Math.abs(at[i] - sec / .9) < 7, String(at)));
  await p.waitForTimeout(7000);
  assert.equal(await p.locator('#list .dev').count(), 2);
  await p.locator('#v-cards').check({ force: true });
  assert.equal(await p.locator('#cards .dev').count(), 2); assert.equal(await p.locator('#cards .print').count(), 5);
  await c.close();
});

test('camera refused: says so, and the shutter saves nothing', async () => {
  const { c, p } = await launch({ deny: true });
  await p.waitForSelector('#toast.on');
  assert.match(await p.textContent('#toast'), /allow the camera/i);
  await p.click('#shut'); await p.waitForTimeout(200);
  assert.equal((await stored(p)).length, 0);
  await c.close();
});

test('a failed save is kept and tried again', async () => {
  const { c, p } = await launch(); await ready(p);
  await p.evaluate(() => { const o = IDBObjectStore.prototype.add; let n = 0; IDBObjectStore.prototype.add = function (x) { if (!n++) throw new DOMException('full', 'QuotaExceededError'); return o.call(this, x) }; document.getElementById('shut').click() });
  await p.waitForSelector('#toast.on'); await p.waitForTimeout(5500);
  assert.equal((await stored(p)).length, 1); assert.doesNotMatch(await p.textContent('#toast'), /undefined/);
  await c.close();
});

test('opens without internet', async () => {
  const { c, p } = await launch(); await p.evaluate(() => navigator.serviceWorker.ready);
  await c.setOffline(true); await p.reload(); await ready(p);
  await p.evaluate(() => document.fonts.load('600 20px "Barlow Condensed"'));
  await c.close();
});

for (const [name, w, h] of [['tall phone', 360, 900], ['short phone', 360, 560], ['tablet', 820, 1180], ['phone on its side', 844, 390]])
  test(`the photo square is a true square inside the glass: ${name}`, async () => {
    const { c, p } = await launch({ viewport: { width: w, height: h } }); await ready(p);
    const [f, s] = await p.evaluate(() => ['finder', 'sq'].map(i => { const r = document.getElementById(i).getBoundingClientRect(); return { x: r.x, y: r.y, w: r.width, h: r.height } }));
    assert.ok(Math.abs(s.w - s.h) < .1); assert.ok(Math.abs(s.w - Math.min(f.w, f.h)) < 1);
    assert.ok(Math.abs(s.y - f.y - (f.h - s.h) * .42) < 1);
    assert.deepEqual(await p.evaluate(() => { const r = document.getElementById('phone').getBoundingClientRect(); return [r.x, r.y, r.width, r.height] }), [0, 0, w, h], 'fills the screen edge to edge');
    await p.click('#shut'); await p.waitForTimeout(200);
    const [x] = await stored(p); assert.equal(x.w, x.h); assert.ok(x.w >= 1080 && x.w <= 1440, String(x.w));
    await c.close();
  });

test('grain is about as strong in the photo as in the viewfinder', async () => {
  const { c, p } = await launch(); await ready(p);
  const all = await p.evaluate(async () => {
    const { expose, paint, bake } = await import('./js/film.js'), { GRAIN, FILMS } = await import('./js/settings.js');
    const grey = document.createElement('canvas'); grey.width = grey.height = 1080;
    const g = grey.getContext('2d'); g.fillStyle = '#808080'; g.fillRect(0, 0, 1080, 1080);
    // both at the size they are seen on a phone, spread of brightness in a small flat patch
    const spread = (el, n) => {
      const v = document.createElement('canvas'); v.width = v.height = 1080; const x = v.getContext('2d'); x.imageSmoothingQuality = 'high'; x.drawImage(el, 0, 0, n, n);
      const d = x.getImageData(n * .5, n * .5, 60, 60).data, a = []; for (let i = 0; i < d.length; i += 4) a.push(d[i + 1]);
      const m = a.reduce((s, z) => s + z) / a.length; return Math.sqrt(a.reduce((s, z) => s + (z - m) ** 2, 0) / a.length);
    };
    const out = {};
    for (const k in FILMS) {
      const f = document.createElement('canvas'); paint(f, expose([grey, 0, 0, 1080, 1080], 424, 424, k), k, { amount: FILMS[k].grain * GRAIN.finder, clump: 1, from: 5 });
      out[k] = { finder: spread(f, 930), photo: spread(await createImageBitmap(bake([grey, 0, 0, 1080, 1080], k)), 930) };
    }
    return out;
  });
  for (const k in all) { const r = all[k]; assert.ok(r.photo > 1.5, k + ' visible ' + r.photo); assert.ok(Math.abs(r.finder / r.photo - 1) < .25, `${k} alike: ${JSON.stringify(r)}`) }
  await c.close();
});

test('Warm turns colours into those that were measured, the same as in the Android app', async () => {
  const cube = (await readFile(new URL('../docs/warm.cube', import.meta.url), 'utf8')).split('\n').filter(l => /^[\d.]+ /.test(l)).map(l => l.split(' ').map(v => Math.round(v * 255)));
  const kt = (await readFile(new URL('../android/app/src/main/java/com/designsbyvaibhav/camera/Warm.kt', import.meta.url), 'utf8')).matchAll(/"([A-Za-z0-9+/=]+)"/g);
  const { WARM } = await import('../js/warm.js');
  assert.equal(WARM.length, 13 ** 3 * 3); assert.deepEqual(Buffer.from(WARM), Buffer.from([...kt].map(m => m[1]).join(''), 'base64'));
  assert.ok(cube.flat().every((v, i) => Math.abs(v - WARM[i]) <= 1));
  const { c, p } = await launch(); await ready(p);
  // the steps of the table themselves, painted without grain
  const got = await p.evaluate(async () => {
    const { paint } = await import('./js/film.js'), im = new ImageData(13, 169), o = document.createElement('canvas');
    for (let i = 0; i < 2197; i++) im.data.set([i % 13, (i / 13 | 0) % 13, i / 169 | 0].map(v => Math.round(v * 255 / 12)).concat(255), i * 4);
    paint(o, im, 'Warm', { amount: 0, clump: 1, from: 0 }); return [...o.getContext('2d').getImageData(0, 0, 13, 169).data].filter((_, i) => i % 4 < 3);
  });
  assert.ok(got.every((v, i) => Math.abs(v - WARM[i]) <= 3));
  await c.close();
});

test('bright areas glow in Mono, not in Warm, and dark areas stay dark', async () => {
  const { c, p } = await launch(); await ready(p);
  const r = await p.evaluate(async () => {
    const { bake } = await import('./js/film.js'), { FILMS } = await import('./js/settings.js'), half = document.createElement('canvas'); half.width = half.height = 1080; // black left, white right
    const g = half.getContext('2d'); g.fillRect(0, 0, 1080, 1080); g.fillStyle = '#fff'; g.fillRect(540, 0, 540, 1080); const out = {};
    for (const k of ['Mono', 'Warm']) {
      const v = document.createElement('canvas'); v.width = v.height = 1080; const x = v.getContext('2d'); x.drawImage(await createImageBitmap(bake([half, 0, 0, 1080, 1080], k)), 0, 0);
      const at = X => { const d = x.getImageData(X, 300, 4, 500).data; let s = 0; for (let i = 0; i < d.length; i += 4) s += d[i]; return s / 2000 };
      out[k] = { near: at(524), far: at(200), white: at(800) };
    }
    FILMS.Mono.glow = 0; const v = document.createElement('canvas'); v.width = v.height = 1080; const x = v.getContext('2d'); x.drawImage(await createImageBitmap(bake([half, 0, 0, 1080, 1080], 'Mono')), 0, 0);
    const d = x.getImageData(524, 300, 4, 500).data; let s = 0; for (let i = 0; i < d.length; i += 4) s += d[i]; window.dull = s / 2000;
    return out;
  });
  assert.ok(r.Mono.near > await p.evaluate(() => window.dull) + .5, JSON.stringify(r) + await p.evaluate(() => window.dull)); assert.ok(Math.abs(r.Warm.near - r.Warm.far) < 2.5, JSON.stringify(r));
  for (const k in r) { assert.ok(r[k].far < 25); assert.ok(r[k].white > 235) }
  await c.close();
});

test('holding the shutter takes one photo and records until it is let go; it plays, pauses and goes on', async () => {
  let { c, p, dir, errors } = await launch(BOTH); await ready(p);
  await p.evaluate(() => document.getElementById('open').focus());
  await holdShutter(p, 500 + 2600); // 350 ms to become a hold
  await p.waitForTimeout(600);
  const all = await stored(p), said = await voices(p); assert.equal(all.length, 1); assert.equal(said.length, 1); assert.ok(said[0].size > 1000);
  assert.equal(await p.evaluate(() => document.querySelector('.rec')), null);
  await p.click('#shut'); await p.waitForTimeout(300); assert.equal((await stored(p)).length, 2); assert.equal((await voices(p)).length, 1, 'a tap has no voice');
  assert.deepEqual(errors, []); await c.close();
  ({ c, p, errors } = await launch(BOTH, dir)); await ready(p); await p.click('#open'); await p.waitForTimeout(700);
  assert.deepEqual(await p.locator('#list .print').evaluateAll(a => a.map(e => !!e.querySelector('.has'))), [false, true]);
  assert.match(await p.locator('#list img').nth(1).getAttribute('alt'), /with your voice$/);
  await p.locator('#list .tap').nth(1).click(); await p.waitForSelector('#big.on'); await p.waitForTimeout(700);
  assert.equal(await p.textContent('#hold .player span'), '0:02');
  await p.click('#play'); await p.waitForTimeout(900); assert.equal(await p.getAttribute('#play', 'aria-label'), 'Pause your voice');
  await p.click('#hold .player'); await p.waitForTimeout(200); assert.equal(await p.getAttribute('#play', 'aria-label'), 'Play your voice');
  const turn = () => p.evaluate(() => parseFloat(document.querySelector('#play .turn').style.strokeDasharray)); const half = await turn(); assert.ok(half > 15 && half < 80, String(half));
  assert.ok(await p.isVisible('#big.on'), 'the player does not put it down');
  await p.click('#play'); await p.waitForTimeout(300); assert.ok(await turn() > half, 'goes on from there');
  await p.waitForFunction(() => document.getElementById('play').ariaLabel === 'Play your voice'); assert.ok(Number.isNaN(await turn()), 'back at the start');
  assert.deepEqual(errors, []); await c.close();
});

test('a voice note stops by itself at the limit, which is 20 seconds; nothing else works meanwhile', async () => {
  const { c, p } = await launch(BOTH); await ready(p);
  assert.equal(await p.evaluate(async () => { const { VOICE } = await import('./js/settings.js'), m = VOICE.most; VOICE.most = 3; return m }), 20);
  const b = await p.locator('#shut').boundingBox(); await p.mouse.move(b.x + 40, b.y + 40); await p.mouse.down(); await p.waitForTimeout(1000);
  assert.ok(await p.evaluate(() => !!document.querySelector('.rec'))); assert.equal(await p.textContent('#left'), '0:03');
  const f = await p.evaluate(() => { const v = document.getElementById('scene'); window.was = v.toDataURL(); document.getElementById('open').click(); return document.querySelector('.gal') }); assert.equal(f, null);
  await p.waitForTimeout(300); assert.ok(await p.evaluate(() => window.was === document.getElementById('scene').toDataURL()), 'the viewfinder stands still');
  await p.waitForTimeout(2800); assert.equal(await p.evaluate(() => document.querySelector('.rec')), null); assert.equal((await voices(p)).length, 1);
  await p.mouse.up(); await p.waitForTimeout(300); assert.equal((await voices(p)).length, 1); assert.equal((await stored(p)).length, 1);
  await c.close();
});

test('without a microphone the photo is still saved, and it says so', async () => {
  const { c, p } = await launch({ init: () => { const real = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices); navigator.mediaDevices.getUserMedia = async q => { if (q.audio) throw new DOMException('no', 'NotAllowedError'); return real(q) } } }); await ready(p);
  await holdShutter(p, 700); await p.waitForTimeout(300);
  assert.equal((await stored(p)).length, 1); assert.equal((await voices(p)).length, 0); assert.match(await p.textContent('#toast'), /microphone/); assert.equal(await p.evaluate(() => document.querySelector('.rec')), null);
  await c.close();
});

// a stand-in for the browser's own speech recognition
const EAR = () => {
  window.SpeechRecognition = class {
    static async available(q) { window.asked = q; return 'available' }
    get processLocally() { return this.p } set processLocally(v) { this.p = v }
    start() { if (!this.p) throw new Error('not on the device'); setTimeout(() => this.onstart(), 10) }
    stop() { this.onresult({ resultIndex: 0, results: [Object.assign([{ transcript: 'hello sea ' }], { isFinal: true })] }); this.onend() }
    abort() {}
  };
};
for (const [name, init] of [['with words, the photo can also be saved as an A4 poster', EAR], ['without words, save saves the Polaroid and nobody hears about posters', () => { delete window.SpeechRecognition; delete window.webkitSpeechRecognition }], ['a browser that would send the sound away is not used', () => { window.webkitSpeechRecognition = window.SpeechRecognition = class { constructor() { window.sent = true } } }]])
  test(name, async () => {
    const { c, p, errors } = await launch({ ...BOTH, init, acceptDownloads: true }); await ready(p);
    await p.evaluate(async () => { (await import('./js/settings.js')) });
    await holdShutter(p, 1900); await p.waitForTimeout(300);
    await p.evaluate(async () => { const s = await import('./js/store.js'), x = (await s.all())[0], v = (await s.all('voices'))[0]; await s.add({ ...x, id: 'old', t: new Date(2026, 0, 5, 18, 5, 9).getTime() }); await s.add({ id: 'old', blob: v.blob }, 'voices') });
    await p.reload(); await ready(p); await p.click('#open'); await p.waitForTimeout(700); await p.locator('#list .tap').nth(1).click(); await p.waitForSelector('#big.on'); await p.waitForTimeout(4500);
    if (init !== EAR) {
      const [d] = await Promise.all([p.waitForEvent('download'), p.click('#save')]); assert.equal(d.suggestedFilename(), 'photo-2026-01-05-180509.jpg'); assert.ok(!await p.isVisible('#choice')); assert.equal(await p.evaluate(() => window.sent), undefined);
      assert.deepEqual(errors, []); return c.close();
    }
    assert.equal(await p.evaluate(() => window.asked.processLocally), true);
    await p.click('#save'); await p.waitForTimeout(300); assert.ok(await p.isVisible('#choice')); assert.equal(await p.evaluate(() => getComputedStyle(document.getElementById('choice')).borderRadius), '4px');
    await p.goBack(); await p.waitForTimeout(300); assert.ok(!await p.isVisible('#choice')); assert.ok(await p.isVisible('#big.on'), 'back closes one thing at a time');
    await p.click('#save'); await p.waitForTimeout(250); await p.click('#poster'); await p.waitForSelector('#sheet canvas'); assert.equal(await p.getAttribute('#sheet canvas', 'aria-label'), 'Your poster: Hello sea.');
    const [d] = await Promise.all([p.waitForEvent('download'), p.click('#keep')]); assert.equal(d.suggestedFilename(), 'poster-2026-01-05-180509.jpg');
    const f = await readFile(await d.path()); assert.deepEqual([f[13], f.readUInt16BE(14), f.readUInt16BE(16)], [1, 300, 300], 'A4 in print');
    await p.waitForTimeout(300); await p.goBack(); await p.waitForTimeout(400); assert.ok(!await p.isVisible('#proof')); assert.ok(await p.isVisible('#big.on'));
    await p.click('#save'); await p.waitForTimeout(250); const [q] = await Promise.all([p.waitForEvent('download'), p.click('#polaroid')]); assert.equal(q.suggestedFilename(), 'photo-2026-01-05-180509.jpg'); assert.ok(await p.isVisible('#big.on'));
    await p.click('#close'); await p.waitForSelector('#hold:empty', { state: 'attached' });
    assert.deepEqual(errors, []); await c.close();
  });

test('a browser that went away on the question about speech is not asked again', async () => {
  const { c, p } = await launch({ ...BOTH, init: () => { window.asks = 0; window.SpeechRecognition = class { static available() { window.asks++; return new Promise(() => {}) } get processLocally() { return true } } } }); await ready(p);
  await holdShutter(p, 1700); await p.waitForTimeout(500); assert.equal(await p.evaluate(() => window.asks), 1); assert.equal((await voices(p)).length, 1, 'the voice was stored first');
  await p.reload(); await ready(p); await p.click('#open'); await p.waitForTimeout(700); await p.locator('#list .tap').first().click(); await p.waitForTimeout(700); assert.equal(await p.evaluate(() => window.asks), 0);
  await c.close();
});

test('words fit on a poster, without touching the photo', async () => {
  const { c, p } = await launch(); await ready(p);
  const r = await p.evaluate(async () => {
    const { block, poster } = await import('./js/keep.js'), { ready } = await import('./js/pen.js'), { WORDS_MOST } = await import('./js/settings.js'); await ready();
    const t = 'We finally made it. We climbed all the way up, and my legs were shaking, but then the clouds opened and the sky was so blue. '.repeat(14);
    const grey = document.createElement('canvas'); grey.width = grey.height = 64; const g = grey.getContext('2d'); g.fillStyle = '#888'; g.fillRect(0, 0, 64, 64); const src = grey.toDataURL();
    const out = [];
    for (const n of [20, 60, 158, 260, 284, 350, 374, 398, 428, 446, 476, 500, 1000, WORDS_MOST]) {
      const words = t.slice(0, n), cv = await poster(src, '', '', words, 620), d = cv.getContext('2d').getImageData(0, 0, 620, 555).data; let left = 999, right = 0;
      for (let i = 0; i < d.length; i += 4) if (d[i + 2] - d[i] > 50) { const x = i / 4 % 620; left = Math.min(left, x); right = Math.max(right, x) }
      const b = block(document.createElement('canvas').getContext('2d'), words); out.push({ n, left, right, tall: b.tall });
    }
    return out;
  });
  for (const b of r) assert.ok(b.tall <= 750 && b.left >= 12 && b.right <= 307, JSON.stringify(b));
  await c.close();
});

test('a browser that stops at every pause still hears all of it, and older words get another try', async () => {
  const { c, p, errors } = await launch({ ...BOTH, init: () => {
    const say = ['we went up', 'it was closed', 'the sea was ours']; window.starts = 0;
    window.SpeechRecognition = class {
      static async available() { return 'available' }
      get processLocally() { return true } set processLocally(v) {}
      start() { const i = window.starts++; setTimeout(() => this.onstart(), 10); if (i < 2) setTimeout(() => this.end(i), 150) }
      end(i) { this.onresult({ resultIndex: 0, results: [Object.assign([{ transcript: say[i] }], { isFinal: true })] }); this.onend?.() }
      stop() { this.end(2) } abort() {}
    };
  } }); await ready(p);
  await holdShutter(p, 1700); await p.waitForTimeout(300);
  await p.evaluate(async () => { const s = await import('./js/store.js'), x = (await s.all())[0], v = (await s.all('voices'))[0]; await s.add({ ...x, id: 'old', t: new Date(2026, 0, 5, 18, 5, 9).getTime() }); await s.add({ id: 'old', blob: v.blob }, 'voices'); await s.add({ id: 'old', words: 'We went up.' }, 'words') });
  const words = () => p.evaluate(async () => (await (await import('./js/store.js')).all('words')).filter(w => w.id.startsWith('old')));
  const open = async () => { await p.reload(); await ready(p); await p.click('#open'); await p.waitForTimeout(700); await p.locator('#list .tap').nth(1).click(); await p.waitForSelector('#big.on') };
  await open(); await p.waitForTimeout(5000);
  assert.deepEqual(await words(), [{ id: 'old', words: 'We went up.' }, { id: 'old whole', words: 'We went up it was closed the sea was ours.' }]);
  await open(); await p.waitForTimeout(1500); assert.equal(await p.evaluate(() => window.starts), 0, 'whole words are not written down again');
  await p.click('#save'); await p.waitForTimeout(300); await p.click('#poster'); await p.waitForSelector('#sheet canvas'); assert.match(await p.getAttribute('#sheet canvas', 'aria-label'), /the sea was ours/);
  assert.deepEqual(errors, []); await c.close();
});

test('photos of the first version are all still there', async () => {
  const { c, p, dir } = await launch(); await ready(p);
  // stored the way it did that
  await p.evaluate(() => new Promise((ok, no) => {
    const cv = document.createElement('canvas'); cv.width = cv.height = 1080;
    cv.toBlob(blob => { const q = indexedDB.open('polaroids', 1); q.onerror = no; q.onupgradeneeded = () => q.result.createObjectStore('photos', { keyPath: 'id' }); q.onsuccess = () => { const t = q.result.transaction('photos', 'readwrite'); for (const [i, film] of ['Classic', 'Sunny', 'Cool', 'Mono'].entries()) t.objectStore('photos').add({ id: 'first' + i, t: Date.now() - 1e7 - i, offset: 0, film, blob }); t.oncomplete = ok } }, 'image/jpeg');
  }));
  await c.close();
  const again = await launch({}, dir); await ready(again.p); await again.p.click('#open'); await again.p.waitForTimeout(500);
  assert.equal(await again.p.locator('#list .print').count(), 4); assert.deepEqual(again.errors, []);
  await again.p.waitForFunction(() => [...document.querySelectorAll('#list img')].every(i => i.naturalWidth === 1080));
  await again.c.close();
});

test('tapping a Polaroid lifts that same one up, and it goes back to its place', async () => {
  const { c, p, errors } = await launch(); await ready(p);
  await p.evaluate(() => { for (let i = 0; i < 3; i++) document.getElementById('shut').click() });
  await p.click('#open'); await p.waitForTimeout(700);
  const box = q => p.evaluate(q => { const r = document.querySelector(q).getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2, r.width, r.height] }, q);
  const near = (a, b, d) => a.forEach((v, i) => assert.ok(Math.abs(v - b[i]) < d, `${a} is not ${b}`));
  const freeze = at => p.evaluate(at => { const a = document.getElementById('hold').getAnimations()[0]; a.pause(); a.currentTime = at }, at);
  const down = { tap: () => p.mouse.click(195, 420), close: () => p.click('#close'), back: () => p.goBack(), key: () => p.keyboard.press('Escape') };
  for (const [view, how] of [['list', 'close'], ['cards', 'tap'], ['list', 'back'], ['cards', 'key']]) {
    await p.evaluate(v => document.getElementById(v === 'list' ? 'v-time' : 'v-cards').click(), view);
    await p.waitForTimeout(100);
    const small = view === 'list' ? '#list li:nth-child(2) .print' : '#cards .print:nth-child(1)', start = await box(small);
    await p.mouse.click(start[0], start[1] - start[3] * .1); // a real tap: Chrome's back button skips steps made without one
    await p.waitForSelector('#big.on'); await freeze(0);
    near(await box('#hold .print'), start, 1.5); // starts exactly on top of the one that was tapped
    assert.equal(await p.evaluate(q => getComputedStyle(document.querySelector(q)).visibility, small), 'hidden');
    assert.equal(await p.getAttribute('#hold img', 'src'), await p.getAttribute(small + ' img', 'src'));
    await p.evaluate(() => document.getElementById('hold').getAnimations()[0].finish());
    const [x, y, w] = await box('#hold .print'); near([x, y, w], [195, 380, 354], 2);
    assert.equal(await p.locator('#hold .dev .around').count(), 1); assert.match(await p.textContent('#hold b'), /^\d+ \w+ \d{4}$/);
    assert.equal(await p.evaluate(() => document.activeElement.id), 'close');
    await p.waitForTimeout(100); await down[how](); await p.waitForSelector('#hold:empty', { state: 'attached' });
    near(await box(small), start, .1);
    assert.equal(await p.evaluate(q => getComputedStyle(document.querySelector(q)).visibility, small), 'visible');
  }
  // tapping while it is still on its way up
  await p.evaluate(() => { document.querySelector('#cards .tap').click() }); await p.waitForSelector('#big.on'); await p.mouse.click(195, 420);
  await p.waitForSelector('#hold:empty', { state: 'attached' });
  assert.equal((await stored(p)).length, 3); assert.deepEqual(errors, []);
  await c.close();
});

test('a developed Polaroid can be saved to the phone, frame included; a developing one can not yet', async () => {
  const { c, p, errors } = await launch({ acceptDownloads: true }); await ready(p);
  await p.click('#shut'); await p.waitForTimeout(200);
  await p.evaluate(async () => {
    const s = await import('./js/store.js'), x = (await s.all())[0];
    await s.add({ ...x, id: 'old', t: new Date(2026, 0, 5, 18, 5, 9).getTime() });
  });
  await p.reload(); await ready(p); await p.click('#open'); await p.waitForTimeout(700);
  const open = async n => { await p.locator('#list .tap').nth(n).click(); await p.waitForSelector('#big.on'); await p.waitForTimeout(600) };
  let got = 0; p.on('download', () => got++);
  await open(0);
  assert.equal(await p.getAttribute('#save', 'aria-disabled'), 'true');
  await p.locator('#save').click({ force: true }); await p.waitForTimeout(400);
  assert.equal(got, 0); assert.match(await p.textContent('#toast'), /Still developing/);
  assert.ok(await p.isVisible('#big.on'), 'stays up'); await p.click('#close'); await p.waitForTimeout(600);
  await open(1);
  assert.equal(await p.getAttribute('#save', 'aria-disabled'), 'false');
  assert.deepEqual(await p.locator('#hold .print > :is(b, small)').allTextContents(), ['5 January 2026', '6:05 pm']);
  const [d] = await Promise.all([p.waitForEvent('download'), p.click('#save')]);
  assert.equal(d.suggestedFilename(), 'photo-2026-01-05-180509.jpg');
  const data = (await readFile(await d.path())).toString('base64');
  const [w, h, frame, inside] = await p.evaluate(async data => {
    const i = new Image(); i.src = 'data:image/jpeg;base64,' + data; await i.decode();
    const v = document.createElement('canvas'); v.width = i.width; v.height = i.height; const x = v.getContext('2d'); x.drawImage(i, 0, 0);
    return [i.width, i.height, [...x.getImageData(20, 700, 1, 1).data], [...x.getImageData(600, 600, 1, 1).data]];
  }, data);
  assert.deepEqual([w, h], [1262, 1587]); assert.ok(frame.every((v, i) => Math.abs(v - [247, 246, 243, 255][i]) < 3), 'off-white frame'); assert.ok(Math.min(...inside) < 200, 'picture');
  assert.ok(await p.isVisible('#big.on')); assert.equal((await stored(p)).length, 2);
  assert.deepEqual(errors, []); await c.close();
});

test('no code can delete or overwrite a photo', async () => {
  const root = new URL('../', import.meta.url);
  for (const f of ['sw.js', ...(await readdir(new URL('js/', root))).map(f => 'js/' + f)]) {
    const code = await readFile(new URL(f, root), 'utf8');
    assert.doesNotMatch(code, /deleteDatabase|deleteObjectStore|objectStore\([^)]*\)\.(delete|clear|put)|cursor\.(delete|update)/, f);
  }
});

});
