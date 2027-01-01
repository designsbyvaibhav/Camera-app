// What a voice says, written down by the device itself: the recording is never sent anywhere. Null when the
// browser can't do it on the device, which is still the case for most; nobody hears about it then.
// Gives { words, whole }; whole: as far as the browser can tell, nothing is missing.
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
  if (!tongue) return null;
  const { parts, whole } = await listen(R, tongue, await decode(blob)), words = tidy(parts);
  return words && { words, whole };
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
  const parts = []; let whole = false;
  try {
    await ac.resume(); from.buffer = sound; from.connect(to);
    Object.assign(r, { lang, processLocally: true, continuous: true, interimResults: false });
    const track = to.stream.getAudioTracks()[0];
    await new Promise(ok => {
      let begun = false, over = false, bad = false;
      const late = setTimeout(ok, VOICE.hear + sound.duration * 2000), done = () => { clearTimeout(late); ok() };
      r.onresult = e => { for (let i = e.resultIndex; i < e.results.length; i++) if (e.results[i].isFinal) parts.push(e.results[i][0].transcript) };
      r.onerror = e => { if (e?.error !== 'no-speech') bad = true };
      // it can stop at a pause; then the voice waits until it listens again
      r.onend = async () => {
        if (bad || over) { whole = !bad; return done() }
        try { await ac.suspend(); r.start(track) } catch { done() }
      };
      from.onended = () => { over = true; setTimeout(() => r.stop(), 500) };
      r.onstart = () => { if (begun) ac.resume(); else { begun = true; from.start() } };
      r.start(track);
    });
  } finally { try { r.onend = null; r.abort() } catch {} ac.close() }
  return { parts, whole };
}

// no more than fits on a poster, and never half a word
export const fit = (t, most = WORDS_MOST) => t.length <= most ? t : t.slice(0, most).replace(/[\s,.]*\s\S*$/, '') + '…';
export function tidy(parts) {
  const t = parts.map(p => p.trim()).join(' ').replace(/\s+/g, ' ').trim();
  return t ? fit(t[0].toUpperCase() + t.slice(1) + (/[\p{L}\p{N}]$/u.test(t) ? '.' : '')) : null;
}
