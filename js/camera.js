// The phone's camera, as a hidden video that the viewfinder is painted from.
const video = document.getElementById('vid');
let stream = null, starting = null;

export const live = () => !!stream && video.readyState >= 2 && video.videoWidth > 0;
export const source = () => video;

// Resolves to null when the camera runs, or to a sentence saying why it doesn't.
export function start() {
  if (stream) return Promise.resolve(null);
  return starting ??= run().finally(() => { starting = null });
}

// The microphone is asked for together with the camera, so that no question gets in the way of the first voice
// note. Only once: after a refusal it is asked again when the shutter is held.
const state = name => navigator.permissions?.query({ name }).then(p => p.state, () => null) ?? null;
const ASKED = 'asked for the microphone';
async function ask() {
  const video = { facingMode: 'environment', width: { ideal: 2560 }, height: { ideal: 1440 } }, get = q => navigator.mediaDevices.getUserMedia(q);
  let once = true;
  try { once = !localStorage.getItem(ASKED) } catch {}
  if (once && await state('microphone') === 'prompt' && await state('camera') === 'prompt') {
    try { localStorage.setItem(ASKED, 1) } catch {}
    const s = await get({ audio: true, video }).catch(() => null);
    if (s) { for (const t of s.getAudioTracks()) { t.stop(); s.removeTrack(t) } return s }
  }
  return get({ audio: false, video });
}

async function run() {
  if (!navigator.mediaDevices?.getUserMedia) return 'The camera needs a\nsecure (https) address.';
  let s;
  try {
    s = await ask();
    if (document.hidden) { s.getTracks().forEach(t => t.stop()); return null }
    stream = s;
    s.getVideoTracks()[0].onended = () => { if (stream === s) { stop(); if (!document.hidden) start() } };
    video.srcObject = s;
    await video.play();
    return null;
  } catch (e) {
    if (document.hidden) { stop(); return null }
    s?.getTracks().forEach(t => t.stop());
    stop();
    if (e?.name === 'NotAllowedError') return 'Please allow the camera.';
    if (e?.name === 'NotFoundError') return 'No camera found.';
    return 'The camera won’t start.\nPress the shutter.';
  }
}

export function stop() {
  stream?.getTracks().forEach(t => t.stop());
  stream = null;
  video.srcObject = null;
}
