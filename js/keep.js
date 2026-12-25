// Saves a copy of one Polaroid to the phone, frame and all. The one in the app stays as it is.
import { COPY } from './settings.js';

// the finished Polaroid as a JPEG, drawn like .print in styles.css
async function draw(src, date, time) {
  const img = new Image(); img.src = src; await img.decode();
  const n = img.naturalWidth, u = n / COPY.picture, side = COPY.side * u, H = Math.round(side + n + COPY.strip * u), W = Math.round(n + 2 * side);
  const cv = document.createElement('canvas'); cv.width = W; cv.height = H;
  const c = cv.getContext('2d'), css = getComputedStyle(document.documentElement), look = name => css.getPropertyValue(name);
  const font = size => `500 ${size * u}px ${look('--num')}`;
  await document.fonts.load(font(COPY.text)).catch(() => {});
  c.fillStyle = '#fff'; c.fillRect(0, 0, W, H);
  c.save(); c.beginPath(); c.roundRect(side, side, n, n, COPY.corner * u); c.clip(); c.drawImage(img, side, side); c.restore();
  c.textAlign = 'center'; c.textBaseline = 'middle';
  const line = (words, size, colour, at) => { c.font = font(size); c.fillStyle = look(colour); c.fillText(words, W / 2, side + n + COPY.strip * u * look(at)) };
  line(date, COPY.text, '--ink', '--date-at');
  line(time, COPY.text * look('--time-size'), '--mute', '--time-at');
  return new Promise((ok, no) => cv.toBlob(b => b ? ok(b) : no(new Error('empty')), 'image/jpeg', COPY.quality));
}

// Resolves to what to tell the user, or null when the phone already does that itself.
export async function keep(src, when, date, time) {
  const two = n => String(n).padStart(2, '0');
  const name = `photo-${when.getFullYear()}-${two(when.getMonth() + 1)}-${two(when.getDate())}-${two(when.getHours())}${two(when.getMinutes())}${two(when.getSeconds())}.jpg`;
  const file = new File([await draw(src, date, time)], name, { type: 'image/jpeg' });
  // on an iPhone a download ends up in Files; its share sheet has "Save Image"
  const apple = /iP(hone|ad|od)/.test(navigator.userAgent) || (/Mac/.test(navigator.userAgent) && navigator.maxTouchPoints > 1);
  if (apple && navigator.canShare?.({ files: [file] })) {
    await navigator.share({ files: [file] }).catch(e => { if (e?.name !== 'AbortError') throw e });
    return null;
  }
  const a = document.createElement('a'), url = URL.createObjectURL(file);
  a.href = url; a.download = name; a.click();
  setTimeout(() => URL.revokeObjectURL(url), 60000);
  return 'Saving to your phone’s Download folder.';
}
