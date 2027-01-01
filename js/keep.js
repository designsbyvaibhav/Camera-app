// Saves a copy of one Polaroid to the phone, frame and all, or a poster to print. The photo in the app stays as it is.
import { QUALITY, A4 } from './settings.js';
import { line, lines, look, part, hand, ready, REACH } from './pen.js';

const load = async src => { const i = new Image(); i.src = src; await i.decode(); return i };
const canvas = (w, h) => { const c = document.createElement('canvas'); c.width = Math.round(w); c.height = Math.round(h); return c };
const jpeg = cv => new Promise((ok, no) => cv.toBlob(b => b ? ok(b) : no(new Error('empty')), 'image/jpeg', QUALITY));

// the finished Polaroid, with the same proportions as in the gallery
async function framed(src, date, time) {
  const [img] = await Promise.all([load(src), ready()]), n = img.naturalWidth, side = part('--side'), w = n / (1 - 2 * side);
  const tall = part('--head') + 1 - 2 * side + part('--strip'), cv = canvas(w, w * tall), c = cv.getContext('2d');
  c.fillStyle = look('--paper'); c.fillRect(0, 0, cv.width, cv.height); c.drawImage(img, w * side, w * part('--head'));
  c.fillStyle = look('--pen');
  const y = at => w * (tall - part('--strip') * (1 - at));
  line(c, date, w / 2, y(part('--date-at')), w * part('--date-size'));
  line(c, time, w / 2, y(part('--time-at')), w * part('--time-size'), part('--time-space'));
  return jpeg(cv);
}

/* An A4 sheet to print: the date and time, the photo, and what was said with it (REF-010 in docs/plan.md).
   It is laid out on a sheet of 1240 by 1754; at 2480 wide it has 300 dots per inch, sharp in print. */
const SHEET = 1240, PHOTO = { wide: 540, x: 620, y: 960 }, WORDS = { wide: 464, x: 322, end: 1078, tall: 750, least: 16 };
// (the words lean, so their last lines come closest to the photo: this wide, they stay clear of it)
const DATE = { y: 150, wide: 840 }; // the date and time are those of a Polaroid this wide

// the words, as big as they fit
export function block(c, words) {
  const t = `“${words}”`;
  for (let size = 55; ; size--) {
    c.font = hand(size);
    const rows = lines(c, t, WORDS.wide, words.length < 300), step = size * 1.42, tall = (rows.length - 1) * step + size * (REACH.up + REACH.down);
    if (tall <= WORDS.tall && rows.every(r => c.measureText(r).width <= WORDS.wide) || size <= WORDS.least) return { rows, step, tall, size };
  }
}
let grain; // of the paper; on something small it can't be seen
function paper(c) {
  if (!grain) {
    grain = canvas(256, 256); const g = grain.getContext('2d'), im = g.createImageData(256, 256);
    for (let i = 0; i < im.data.length; i += 4) { im.data.fill(Math.random() < .5 ? 0 : 255, i, i + 3); im.data[i + 3] = Math.random() * 16 }
    g.putImageData(im, 0, 0);
  }
  c.fillStyle = c.createPattern(grain, 'repeat'); c.fillRect(0, 0, c.canvas.width, c.canvas.height);
}
export async function poster(src, date, time, words, width = A4) {
  const [img] = await Promise.all([load(src), ready()]), cv = canvas(width, width * 297 / 210), c = cv.getContext('2d'), blue = look('--pen');
  c.fillStyle = look('--sheet'); c.fillRect(0, 0, cv.width, cv.height); if (width >= SHEET) paper(c);
  c.scale(width / SHEET, width / SHEET); c.imageSmoothingQuality = 'high';
  c.drawImage(img, PHOTO.x, PHOTO.y, PHOTO.wide, PHOTO.wide);
  Object.assign(c, { fillStyle: blue, strokeStyle: blue, lineWidth: .7, lineCap: 'round', lineJoin: 'round' });
  line(c, date, SHEET / 2, DATE.y, DATE.wide * part('--date-size'));
  line(c, time, SHEET / 2, DATE.y + DATE.wide * part('--strip') * (part('--time-at') - part('--date-at')), DATE.wide * part('--time-size'), part('--time-space'));
  const b = block(c, words);
  c.save(); c.translate(WORDS.x, WORDS.end - b.tall / 2); c.rotate(-8 * Math.PI / 180); c.textAlign = 'center'; c.font = hand(b.size);
  b.rows.forEach((t, i) => { const y = -b.tall / 2 + REACH.up * b.size + i * b.step; c.fillText(t, 0, y); c.strokeText(t, 0, y) });
  c.restore();
  // from the words, once around, to the photo
  c.lineWidth = 3; c.stroke(new Path2D('M262 1112C320 1172 395 1200 452 1203C520 1206 566 1190 557 1163C547 1138 490 1143 476 1172C460 1208 505 1262 604 1256M584 1237Q596 1249 604 1256Q592 1263 580 1275'));
  return cv;
}
// As a file for the printer. The size of the sheet is written in it, so that it comes out as A4.
async function printable(cv) {
  const f = new Uint8Array(await (await jpeg(cv)).arrayBuffer());
  if (String.fromCharCode(...f.subarray(6, 10)) === 'JFIF') { const dots = Math.round(cv.width * 25.4 / 210); f[13] = 1; for (const i of [14, 16]) { f[i] = dots >> 8; f[i + 1] = dots & 255 } }
  return new Blob([f], { type: 'image/jpeg' });
}

// Resolves to whether there is something to tell: on an iPhone the share sheet already does that.
async function handOver(blob, kind, when) {
  const two = n => String(n).padStart(2, '0');
  const name = `${kind}-${when.getFullYear()}-${two(when.getMonth() + 1)}-${two(when.getDate())}-${two(when.getHours())}${two(when.getMinutes())}${two(when.getSeconds())}.jpg`;
  const file = new File([blob], name, { type: 'image/jpeg' });
  // on an iPhone a download ends up in Files; its share sheet has "Save Image"
  const apple = /iP(hone|ad|od)/.test(navigator.userAgent) || (/Mac/.test(navigator.userAgent) && navigator.maxTouchPoints > 1);
  if (apple && navigator.canShare?.({ files: [file] })) {
    await navigator.share({ files: [file] }).catch(e => { if (e?.name !== 'AbortError') throw e });
    return false;
  }
  const a = document.createElement('a'), url = URL.createObjectURL(file);
  a.href = url; a.download = name; a.click();
  setTimeout(() => URL.revokeObjectURL(url), 60000);
  return true;
}
export const keep = async (src, when, date, time) => handOver(await framed(src, date, time), 'photo', when);
export const keepPoster = async (src, when, date, time, words) => handOver(await printable(await poster(src, date, time, words)), 'poster', when);
