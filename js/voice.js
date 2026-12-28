// Records a voice with a photo, and works out how it is drawn on its Polaroid.
import { VOICE } from './settings.js';

let stream = null, tape = null, parts = [], from = 0, ears = null, ac = null;
export let ready = false; // the microphone has worked before, so nothing will be asked
navigator.permissions?.query({ name: 'microphone' }).then(p => { ready = p.state === 'granted'; p.onchange = () => { ready = p.state === 'granted' } }).catch(() => {});

const shut = () => { stream?.getTracks().forEach(t => t.stop()); stream = tape = ears = null };

// Opens the microphone. Rejects when it can't be used.
export async function open() {
  if (!navigator.mediaDevices?.getUserMedia || !window.MediaRecorder) throw new Error('no microphone');
  const s = await navigator.mediaDevices.getUserMedia({ audio: true });
  shut(); stream = s; ready = true;
}
export function record() {
  const type = ['audio/mp4', 'audio/webm;codecs=opus', 'audio/webm'].find(t => MediaRecorder.isTypeSupported(t));
  parts = []; tape = new MediaRecorder(stream, { ...type && { mimeType: type }, audioBitsPerSecond: 96000 });
  tape.ondataavailable = e => { if (e.data.size) parts.push(e.data) };
  tape.start(); from = performance.now();
  try { // only for the waves
    ac ??= new AudioContext(); ac.resume().catch(() => {});
    ears = ac.createAnalyser(); ears.fftSize = 2048; ac.createMediaStreamSource(stream).connect(ears);
  } catch { ears = null }
}
// How loud it is right now, 0 to 1. Quiet speech should still show, hence the root.
const heard = new Float32Array(2048);
export function level() {
  if (!ears) return 0;
  ears.getFloatTimeDomainData(heard);
  let most = 0; for (const v of heard) most = Math.max(most, Math.abs(v));
  return Math.sqrt(Math.min(1, most));
}
// Safe to call at any time. Resolves to the recording, or to null when there is none worth keeping.
export function stop() {
  const t = tape, long = performance.now() - from;
  if (!t) { shut(); return Promise.resolve(null) }
  tape = null;
  return new Promise(ok => {
    t.onstop = () => { shut(); const b = new Blob(parts, { type: t.mimeType }); ok(long >= VOICE.least && b.size ? b : null) };
    if (t.state === 'inactive') t.onstop(); else t.stop();
  });
}

export const decode = async blob => new OfflineAudioContext(1, 1, 44100).decodeAudioData(await blob.arrayBuffer());

// How loud each part of a voice is, 0 to 1, and how many seconds it takes
export const WAVES = 22;
export async function wave(blob) {
  const b = await decode(blob), d = b.getChannelData(0), n = d.length;
  const loud = Array.from({ length: WAVES }, (_, i) => {
    const a = Math.floor(i * n / WAVES), z = Math.max(a + 1, Math.floor((i + 1) * n / WAVES));
    let sum = 0; for (let k = a; k < z; k++) sum += d[k] ** 2;
    return Math.sqrt(Math.sqrt(sum / (z - a)));
  });
  const most = Math.max(...loud), least = Math.min(...loud);
  return { levels: loud.map(v => most - least > .02 ? (v - least) / (most - least) : 0), seconds: b.duration };
}
