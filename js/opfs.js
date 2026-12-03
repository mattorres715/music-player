// Audio bytes live in the Origin Private File System, not as IndexedDB blobs.
// On Android, Chrome has deleted large IndexedDB blob stores under storage
// pressure even when the song records were still there. OPFS is the file
// bucket Chrome documents for large media. It still depends on persistent
// storage being granted; that grant covers the whole origin.

async function rootDir() {
  if (!navigator.storage?.getDirectory) throw new Error('OPFS unavailable');
  return navigator.storage.getDirectory();
}

async function tracksDir(create = true) {
  const root = await rootDir();
  return root.getDirectoryHandle('tracks', { create });
}

export async function opfsAvailable() {
  try {
    await rootDir();
    return true;
  } catch {
    return false;
  }
}

const CHUNK = 1024 * 1024;

function plannedFailure(source) {
  const plan = globalThis.__OPFS_FAIL_PLAN;
  const name = source && source.name;
  if (!plan || !name || !plan[name]) return;
  plan[name] -= 1;
  if (plan[name] <= 0) delete plan[name];
  throw new DOMException('simulated read failure', 'NotReadableError');
}

async function writeStreamed(writable, source) {
  // Pull Uint8Array chunks in the page. writable.write(file) hands Android’s
  // content:// blob to the browser process, which often cannot read it and
  // fails with UnknownError once the file is larger than a small buffer.
  const reader = source.stream().getReader();
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      if (value && value.byteLength) await writable.write(value);
    }
  } finally {
    try { reader.releaseLock(); } catch { /* already released */ }
  }
}

async function writeSliced(writable, source) {
  const size = source.size || 0;
  for (let offset = 0; offset < size; offset += CHUNK) {
    const buf = await source.slice(offset, Math.min(size, offset + CHUNK)).arrayBuffer();
    if (!buf.byteLength) break;
    await writable.write(new Uint8Array(buf));
  }
}

async function abandon(writable) {
  try { await writable.abort(); } catch { try { await writable.close(); } catch { /* ignore */ } }
}

async function writeAll(handle, source) {
  let writable = await handle.createWritable();
  try {
    if (source && typeof source.stream === 'function') {
      try {
        await writeStreamed(writable, source);
        await writable.close();
        return;
      } catch (err) {
        await abandon(writable);
        if (!source.slice || source.size == null) throw err;
        writable = await handle.createWritable();
      }
    }
    await writeSliced(writable, source);
    await writable.close();
  } catch (err) {
    await abandon(writable);
    throw err;
  }
}

export async function writeTrack(id, source) {
  plannedFailure(source);
  const dir = await tracksDir(true);
  const name = String(id);
  const handle = await dir.getFileHandle(name, { create: true });
  try {
    await writeAll(handle, source);
    const saved = await handle.getFile();
    if (!saved.size) {
      const err = new Error('empty copy');
      err.name = 'EmptyFileError';
      throw err;
    }
    return saved.size;
  } catch (err) {
    try { await dir.removeEntry(name); } catch { /* partial copy */ }
    throw err;
  }
}

export async function readTrack(id) {
  const dir = await tracksDir(false);
  const handle = await dir.getFileHandle(String(id));
  return handle.getFile();
}

export async function deleteTrack(id) {
  try {
    const dir = await tracksDir(false);
    await dir.removeEntry(String(id));
  } catch {
    /* already gone */
  }
}

export async function wipeTracks() {
  try {
    const root = await rootDir();
    await root.removeEntry('tracks', { recursive: true });
  } catch {
    /* nothing stored */
  }
}

async function writeJson(name, value) {
  const root = await rootDir();
  const handle = await root.getFileHandle(name, { create: true });
  const writable = await handle.createWritable();
  try {
    await writable.write(JSON.stringify(value));
  } finally {
    await writable.close();
  }
}

async function readJson(name) {
  const root = await rootDir();
  const handle = await root.getFileHandle(name);
  const text = await (await handle.getFile()).text();
  return JSON.parse(text);
}

export async function writeStamp(stamp) {
  await writeJson('library-stamp.json', stamp);
}

export async function writeCatalog(catalog) {
  await writeJson('library-catalog.json', catalog);
}

export async function readCatalog() {
  try {
    const data = await readJson('library-catalog.json');
    if (!data || !Array.isArray(data.songs)) return null;
    return data;
  } catch {
    return null;
  }
}

export async function readStamp() {
  try {
    return await readJson('library-stamp.json');
  } catch {
    return null;
  }
}
