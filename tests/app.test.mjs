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
  await p.goto(URL_);
  return { c, p, dir, errors };
};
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
  assert.equal(await p.textContent('#name'), 'Classic');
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
  assert.equal(await p.locator('#list .day').count(), 1);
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
  await swipe(p, 100); assert.equal(await film(p), 'Classic');
  await swipe(p, -40); assert.equal(await film(p), 'Classic');
  for (const f of ['Sunny', 'Cool', 'Mono', 'Mono']) { await swipe(p, -100); assert.equal(await film(p), f) }
  await p.click('#shut'); await p.waitForTimeout(200);
  assert.equal((await stored(p))[0].film, 'Mono');
  await swipe(p, 100); assert.equal(await film(p), 'Cool');
  // the shutter works while the new film is still sliding in, and uses it
  await p.mouse.move(195, 250); await p.mouse.down(); await p.mouse.move(295, 250); await p.mouse.up();
  await p.evaluate(() => document.getElementById('shut').click()); await p.waitForTimeout(300);
  assert.equal((await stored(p)).sort((a, b) => b.t - a.t)[0].film, 'Sunny');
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
    for (const [id, ago] of [['a', 0], ['b', 65], ['c', 100], ['d', 113], ['e', 3600]]) await s.add({ id, t: Date.now() - ago * 1000, film: 'Classic', offset: 0, blob });
  });
  await p.reload(); await ready(p); await p.click('#open');
  const t = await p.locator('#list .ink').allTextContents();
  assert.deepEqual([t[0], t[1], t[3]], ['2 min left', '60 sec left', 'Almost there']); assert.match(t[2], /^20 sec left$/); assert.match(t[4], /^\d+:\d\d [ap]m$/);
  await p.waitForTimeout(9000);
  assert.equal(await p.locator('#list .dev').count(), 3);
  assert.match((await p.locator('#list .ink').allTextContents())[3], /^\d+:\d\d [ap]m$/);
  await p.waitForTimeout(100); await p.locator('#v-cards').check({ force: true });
  assert.equal(await p.locator('#cards .dev').count(), 3); assert.equal(await p.locator('#cards .card').count(), 5);
  await c.close();
});

test('camera refused: says so, and the shutter saves nothing', async () => {
  const { c, p } = await launch({ deny: true });
  await p.waitForSelector('#toast.on');
  assert.match(await p.textContent('#toast'), /camera is off/i);
  await p.click('#shut'); await p.waitForTimeout(200);
  assert.equal((await stored(p)).length, 0);
  await c.close();
});

test('a failed save is kept and tried again', async () => {
  const { c, p } = await launch(); await ready(p);
  await p.evaluate(() => { const o = IDBObjectStore.prototype.add; let n = 0; IDBObjectStore.prototype.add = function (x) { if (!n++) throw new DOMException('full', 'QuotaExceededError'); return o.call(this, x) }; document.getElementById('shut').click() });
  await p.waitForSelector('#toast.on'); await p.waitForTimeout(5500);
  assert.equal((await stored(p)).length, 1);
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
    assert.deepEqual((await stored(p)).map(x => [x.w, x.h]), [[1080, 1080]]);
    await c.close();
  });

test('grain is about as strong in the photo as in the viewfinder', async () => {
  const { c, p } = await launch(); await ready(p);
  const r = await p.evaluate(async () => {
    const { expose, paint, bake } = await import('./js/film.js'), { GRAIN, LENS } = await import('./js/settings.js');
    const grey = document.createElement('canvas'); grey.width = grey.height = 1080;
    const g = grey.getContext('2d'); g.fillStyle = '#808080'; g.fillRect(0, 0, 1080, 1080);
    // both at the size they are seen on a phone, spread of brightness in a small flat patch
    const spread = (el, n) => {
      const v = document.createElement('canvas'); v.width = v.height = n; const x = v.getContext('2d'); x.imageSmoothingQuality = 'high'; x.drawImage(el, 0, 0, n, n);
      const d = x.getImageData(n * .5, n * .5, 60, 60).data, a = []; for (let i = 0; i < d.length; i += 4) a.push(d[i + 1]);
      const m = a.reduce((s, z) => s + z) / a.length; return Math.sqrt(a.reduce((s, z) => s + (z - m) ** 2, 0) / a.length);
    };
    const f = document.createElement('canvas'); paint(f, expose([grey, 0, 0, 1080, 1080], 424, 424, LENS.finder), 'Classic', { amount: GRAIN.finder, clump: 1, from: 5 });
    const t = performance.now(), photo = await createImageBitmap(bake([grey, 0, 0, 1080, 1080], 'Classic'));
    return { finder: spread(f, 930), photo: spread(photo, 525), bake: performance.now() - t };
  });
  assert.ok(r.photo > 4, 'visible'); assert.ok(Math.abs(r.finder / r.photo - 1) < .25, 'alike');
  await c.close();
});

test('the lens softens edges and lets bright areas glow, without shifting the picture', async () => {
  const { c, p } = await launch(); await ready(p);
  const r = await p.evaluate(async () => {
    const { bake } = await import('./js/film.js'), { LENS } = await import('./js/settings.js');
    const half = document.createElement('canvas'); half.width = half.height = 1080; // black left, white right
    const g = half.getContext('2d'); g.fillRect(0, 0, 1080, 1080); g.fillStyle = '#fff'; g.fillRect(540, 0, 540, 1080);
    const row = async () => {
      const v = document.createElement('canvas'); v.width = v.height = 1080; const x = v.getContext('2d');
      x.drawImage(await createImageBitmap(bake([half, 0, 0, 1080, 1080], 'Mono')), 0, 0);
      return at => { const d = x.getImageData(at, 300, 4, 500).data; let s = 0; for (let i = 0; i < d.length; i += 4) s += d[i]; return s / 2000 };
    };
    const soft = await row(); LENS.photo.soft = LENS.glow = 0; const sharp = await row();
    return { edgeSoft: soft(536), edgeSharp: sharp(536), nearSoft: soft(524), nearSharp: sharp(524), farSoft: soft(200), farSharp: sharp(200), whiteSoft: soft(800), whiteSharp: sharp(800) };
  });
  assert.ok(r.edgeSoft > r.edgeSharp + 5, 'the edge is soft'); assert.ok(r.nearSoft > r.nearSharp + 1.5, 'light spills over the edge'); assert.ok(Math.abs(r.farSoft - r.farSharp) < 8, 'dark areas stay dark'); assert.ok(Math.abs(r.whiteSoft - r.whiteSharp) < 8);
  await c.close();
});

test('the viewfinder is as soft as the photo', async () => {
  const { c, p } = await launch(); await ready(p);
  const r = await p.evaluate(async () => {
    const { expose, paint, bake } = await import('./js/film.js'), { LENS, GRAIN, PHOTO } = await import('./js/settings.js');
    GRAIN.photo = PHOTO.grain = 0;
    // a slightly slanted edge, so it doesn't matter where the pixels fall
    const N = 1080, edge = document.createElement('canvas'); edge.width = edge.height = N;
    const g = edge.getContext('2d'); g.fillStyle = '#444'; g.fillRect(0, 0, N, N); g.fillStyle = '#bbb';
    g.beginPath(); g.moveTo(500, 0); g.lineTo(580, N); g.lineTo(N, N); g.lineTo(N, 0); g.fill();
    // how wide the step from dark to light is, in pixels of the saved photo
    const width = el => {
      const v = document.createElement('canvas'); v.width = v.height = N; const x = v.getContext('2d'); x.drawImage(el, 0, 0, N, N);
      const d = x.getImageData(0, 0, N, N).data, sum = new Float64Array(400), count = new Float64Array(400);
      for (let y = 300; y < 780; y++) for (let X = 440; X < 640; X++) { const k = Math.round((X - 450 - 80 * y / N) * 4); if (k >= 0 && k < 400) { sum[k] += d[(y * N + X) * 4]; count[k]++ } }
      const e = [...sum].map((v, i) => v / count[i]), mean = (a, b) => e.slice(a, b).reduce((s, v) => s + v) / (b - a), lo = mean(100, 140), hi = mean(260, 300);
      const at = q => e.findIndex((v, i) => i > 120 && v > lo + (hi - lo) * q) / 4;
      return at(.85) - at(.15);
    };
    const f = document.createElement('canvas');
    paint(f, expose([edge, 0, 0, N, N], 424, 424, LENS.finder), 'Mono', { amount: 0, clump: 1, from: 0 });
    return { finder: width(f), photo: width(await createImageBitmap(bake([edge, 0, 0, N, N], 'Mono'))) };
  });
  assert.ok(Math.abs(r.finder / r.photo - 1) < .1, JSON.stringify(r));
  await c.close();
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
    const small = `#${view} > :nth-child(2) .print`, start = await box(small);
    await p.mouse.click(start[0], start[1]); // a real tap: Chrome's back button skips steps made without one
    await p.waitForSelector('#big.on'); await freeze(0);
    near(await box('#hold .print'), start, 1.5); // starts exactly on top of the one that was tapped
    assert.equal(await p.evaluate(q => getComputedStyle(document.querySelector(q)).visibility, small), 'hidden');
    assert.equal(await p.getAttribute('#hold img', 'src'), await p.getAttribute(small + ' img', 'src'));
    await p.evaluate(() => document.getElementById('hold').getAnimations()[0].finish());
    const [x, y, w] = await box('#hold .print'); near([x, y, w], [195, 380, 354], 2);
    assert.match(await p.textContent('#hold .ink'), /left$/);
    assert.equal(await p.evaluate(() => document.activeElement.id), 'close');
    await p.waitForTimeout(100); await down[how](); await p.waitForSelector('#hold:empty', { state: 'attached' });
    near(await box(small), start, .1);
    assert.equal(await p.evaluate(q => getComputedStyle(document.querySelector(q)).visibility, small), 'visible');
  }
  // tapping while it is still on its way up
  await p.evaluate(() => { document.querySelector('#cards .print').click() }); await p.waitForSelector('#big.on'); await p.mouse.click(195, 420);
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
  const open = async n => { await p.locator('#list .print').nth(n).click(); await p.waitForSelector('#big.on'); await p.waitForTimeout(600) };
  let got = 0; p.on('download', () => got++);
  await open(0);
  assert.equal(await p.getAttribute('#save', 'aria-disabled'), 'true');
  await p.locator('#save').click({ force: true }); await p.waitForTimeout(400);
  assert.equal(got, 0); assert.match(await p.textContent('#toast'), /Still developing/);
  assert.ok(await p.isVisible('#big.on'), 'stays up'); await p.click('#close'); await p.waitForTimeout(600);
  await open(1);
  assert.equal(await p.getAttribute('#save', 'aria-disabled'), 'false');
  assert.deepEqual(await p.locator('#hold .ink > *').allTextContents(), ['5 January 2026', '6:05 pm']);
  const [dh, th] = await p.evaluate(() => ['b', 'small'].map(q => document.querySelector('#hold .ink ' + q).getBoundingClientRect().height));
  assert.ok(Math.abs(th / dh - .7) < .02, 'the time is smaller');
  const [d] = await Promise.all([p.waitForEvent('download'), p.click('#save')]);
  assert.equal(d.suggestedFilename(), 'photo-2026-01-05-180509.jpg');
  const data = (await readFile(await d.path())).toString('base64');
  const [w, h, frame, inside] = await p.evaluate(async data => {
    const i = new Image(); i.src = 'data:image/jpeg;base64,' + data; await i.decode();
    const v = document.createElement('canvas'); v.width = i.width; v.height = i.height; const x = v.getContext('2d'); x.drawImage(i, 0, 0);
    return [i.width, i.height, [...x.getImageData(20, 700, 1, 1).data], [...x.getImageData(600, 600, 1, 1).data]];
  }, data);
  assert.deepEqual([w, h], [1230, 1426]); assert.ok(Math.min(...frame) > 250, 'white frame'); assert.ok(Math.min(...inside) < 200, 'picture');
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
