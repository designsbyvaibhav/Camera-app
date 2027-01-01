// Where the photos and voices live: on this device, in the browser's own databases.
//
// THE ONE RULE THAT NEVER CHANGES: no photo or voice is ever deleted. This file can add them and read
// them, and nothing else. Do not add a way to delete, overwrite or clear them. If a database version
// ever goes up, the upgrade must keep everything.
//
// Voices and what they say have databases of their own, so the one with the photos never had to change.
// photos: {id, t: ms since 1970, offset: time zone when taken, film, blob}
// voices: {id: that of the photo, blob}    words: {id, words}
// Words that are surely whole are stored as id + WHOLE, next to an earlier try that may miss something.
export const WHOLE = ' whole';
const NAMES = { photos: 'polaroids', voices: 'voices', words: 'words' };
const dbs = {}, opening = {};

function open(what) {
  return opening[what] ??= new Promise((ok, no) => {
    const q = indexedDB.open(NAMES[what], 1), forget = () => { dbs[what] = opening[what] = null };
    q.onupgradeneeded = () => {
      if (!q.result.objectStoreNames.contains(what)) q.result.createObjectStore(what, { keyPath: 'id' });
    };
    q.onsuccess = () => {
      const db = dbs[what] = q.result;
      db.onclose = forget;
      db.onversionchange = () => { db.close(); forget() };
      ok(db);
    };
    q.onerror = () => { forget(); no(q.error) };
  });
}

function write(d, what, thing) {
  return new Promise((ok, no) => {
    const tx = d.transaction(what, 'readwrite', { durability: 'strict' });
    // add, never put: an existing one can't be replaced
    const q = tx.objectStore(what).add(thing);
    // already stored by an earlier try
    q.onerror = e => { if (q.error?.name === 'ConstraintError') { e.preventDefault(); e.stopPropagation() } };
    tx.oncomplete = () => ok();
    tx.onabort = () => no(tx.error);
    tx.commit?.();
  });
}

// With the database open, the write is handed over before this returns.
export async function add(thing, what = 'photos') {
  if (dbs[what]) try { return await write(dbs[what], what, thing) } catch (e) { if (e?.name !== 'InvalidStateError') throw e; dbs[what] = opening[what] = null }
  return write(await open(what), what, thing);
}

async function read(what, ask) {
  const d = await open(what);
  return new Promise((ok, no) => {
    const q = ask(d.transaction(what).objectStore(what));
    q.onsuccess = () => ok(q.result);
    q.onerror = () => no(q.error);
  });
}
export const all = (what = 'photos') => read(what, s => s.getAll());
export const ids = what => read(what, s => s.getAllKeys());
export const get = (what, id) => read(what, s => s.get(id));

// Ask the browser never to clear the photos to save space.
let asked = false;
export function protect() {
  if (asked) return;
  asked = true;
  navigator.storage?.persist?.().catch(() => {});
}
