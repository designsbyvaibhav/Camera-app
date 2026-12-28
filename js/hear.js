// What a voice says, written down by the device itself: the recording is never sent anywhere. Null when the
// browser can't do it on the device, which is still the case for most; nobody hears about it then.
import { VOICE, WORDS_MOST } from './settings.js';
import { decode } from './voice.js';

export async function hear(blob) {
  const R = window.SpeechRecognition ?? window.webkitSpeechRecognition;
  // without this switch the sound would go to a server, so then it isn't used at all
  if (!R?.available || !('processLocally' in R.prototype)) return null;
  // Phones don't have it, and a browser that only pretends to can crash on the question. So phones aren't asked,
  // and if the page ever went away during the question, it is never asked again.
  if (/Android|iPhone|iPad/.test(navigator.userAgent)) return null;
  try { if (localStorage.getItem(ASKING)) return null; localStorage.setItem(ASKING, 1) } catch { return null }
  const tongue = await english(R).finally(() => localStorage.removeItem(ASKING));
  return tongue && tidy(await listen(R, tongue, await decode(blob)));
}

const ASKING = 'asking for speech recognition';
async function english(R) {
  for (const lang of new Set([...navigator.languages.filter(l => /^en\b/i.test(l)), 'en-US'])) {
    const can = await R.available({ langs: [lang], processLocally: true });
    if (can === 'available') return lang;
    if (can === 'downloadable') { R.install?.({ langs: [lang], processLocally: true }).catch(() => {}); return null } // a later try works
  }
  return null;
}

// plays the voice to the recogniser, without a sound
async function listen(R, lang, sound) {
  const ac = new AudioContext(), to = ac.createMediaStreamDestination(), from = ac.createBufferSource(), r = new R();
  const parts = [];
  try {
    await ac.resume(); from.buffer = sound; from.connect(to);
    Object.assign(r, { lang, processLocally: true, continuous: true, interimResults: false });
    await new Promise(ok => {
      const late = setTimeout(ok, VOICE.hear);
      r.onresult = e => { for (let i = e.resultIndex; i < e.results.length; i++) if (e.results[i].isFinal) parts.push(e.results[i][0].transcript) };
      r.onend = r.onerror = () => { clearTimeout(late); ok() };
      from.onended = () => setTimeout(() => r.stop(), 500);
      r.onstart = () => from.start();
      r.start(to.stream.getAudioTracks()[0]);
    });
  } finally { try { r.abort() } catch {} ac.close() }
  return parts;
}

export function tidy(parts) {
  const t = parts.map(p => p.trim()).join(' ').replace(/\s+/g, ' ').trim().slice(0, WORDS_MOST);
  return t ? t[0].toUpperCase() + t.slice(1) + (/[\p{L}\p{N}]$/u.test(t) ? '.' : '') : null;
}
