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

export async function writeTrack(id, source) {
  const dir = await tracksDir(true);
  const handle = await dir.getFileHandle(String(id), { create: true });
  const writable = await handle.createWritable();
  try {
    await writable.write(source);
  } finally {
    await writable.close();
  }
  const saved = await handle.getFile();
  if (!saved.size) {
    const err = new Error('empty copy');
    err.name = 'EmptyFileError';
    throw err;
  }
  return saved.size;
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
