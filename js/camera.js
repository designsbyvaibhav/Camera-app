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

async function run() {
  if (!navigator.mediaDevices?.getUserMedia) return 'The camera only works on a secure (https) address.';
  let s;
  try {
    s = await navigator.mediaDevices.getUserMedia({ audio: false, video: { facingMode: 'environment', width: { ideal: 1920 }, height: { ideal: 1080 } } });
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
    if (e?.name === 'NotAllowedError') return 'The camera is off. Allow camera access for this app to take photos.';
    if (e?.name === 'NotFoundError') return 'No camera was found on this device.';
    return 'The camera couldn’t start. Press the shutter to try again.';
  }
}

export function stop() {
  stream?.getTracks().forEach(t => t.stop());
  stream = null;
  video.srcObject = null;
}
