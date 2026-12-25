// Where the photos live: on this device, in the browser's own database.
//
// THE ONE RULE THAT NEVER CHANGES: no photo is ever deleted. This file can add photos and read
// them, and nothing else. Do not add a way to delete, overwrite or clear them. If the database
// version ever goes up, the upgrade must keep every photo.
const NAME = 'polaroids', PHOTOS = 'photos';
let db = null, opening = null;

export function open() {
  return opening ??= new Promise((ok, no) => {
    const q = indexedDB.open(NAME, 1);
    q.onupgradeneeded = () => {
      if (!q.result.objectStoreNames.contains(PHOTOS)) q.result.createObjectStore(PHOTOS, { keyPath: 'id' });
    };
    q.onsuccess = () => {
      db = q.result;
      db.onclose = forget;
      db.onversionchange = () => { db?.close(); forget() };
      ok(db);
    };
    q.onerror = () => { forget(); no(q.error) };
  });
}
function forget() { db = opening = null }

// photo: {id, t: ms since 1970, offset: time zone when taken, film, blob}
function write(d, photo) {
  return new Promise((ok, no) => {
    const tx = d.transaction(PHOTOS, 'readwrite', { durability: 'strict' });
    // add, never put: an existing photo can't be replaced
    const q = tx.objectStore(PHOTOS).add(photo);
    // already stored by an earlier try
    q.onerror = e => { if (q.error?.name === 'ConstraintError') { e.preventDefault(); e.stopPropagation() } };
    tx.oncomplete = () => ok();
    tx.onabort = () => no(tx.error);
    tx.commit?.();
  });
}

// With the database open, the write is handed over before this returns.
export async function add(photo) {
  if (db) try { return await write(db, photo) } catch (e) { if (e?.name !== 'InvalidStateError') throw e; forget() }
  return write(await open(), photo);
}

export async function all() {
  const d = await open();
  return new Promise((ok, no) => {
    const q = d.transaction(PHOTOS).objectStore(PHOTOS).getAll();
    q.onsuccess = () => ok(q.result);
    q.onerror = () => no(q.error);
  });
}

// Ask the browser never to clear the photos to save space.
let asked = false;
export function protect() {
  if (asked) return;
  asked = true;
  navigator.storage?.persist?.().catch(() => {});
}
