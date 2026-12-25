// A short message at the top of the screen. It leaves by itself, unless told to stay.
import { TOAST_SHOWS } from './settings.js';

const box = document.getElementById('toast');
let timer;
export function toast(message, stay) {
  box.textContent = message; box.classList.add('on'); clearTimeout(timer);
  if (!stay) timer = setTimeout(untoast, TOAST_SHOWS);
}
export function untoast() { clearTimeout(timer); box.classList.remove('on') }
