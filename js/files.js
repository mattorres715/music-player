// Decides which picked files can be copied into the app, and walks folder trees
// including nested subfolders. Chrome on Android often labels real audio as
// application/octet-stream, and webkitdirectory's flat file list can omit
// subfolders even when webkitEntries still has the directory tree.

const PLAYABLE = {
  mp3: 'audio/mpeg',
  mp2: 'audio/mpeg',
  mpga: 'audio/mpeg',
  m4a: 'audio/mp4',
  m4b: 'audio/mp4',
  mp4: 'audio/mp4',
  aac: 'audio/aac',
  ogg: 'audio/ogg',
  oga: 'audio/ogg',
  opus: 'audio/ogg',
  wav: 'audio/wav',
  wave: 'audio/wav',
  flac: 'audio/flac',
  webm: 'audio/webm',
  weba: 'audio/webm',
  aiff: 'audio/aiff',
  aif: 'audio/aiff',
};

const UNPLAYABLE = {
  wma: 'Chrome can’t play WMA files.',
  asf: 'Chrome can’t play WMA/ASF files.',
  wmv: 'This is a video file, not audio Chrome can play here.',
  ape: 'Chrome can’t play Monkey’s Audio (APE) files.',
  tak: 'Chrome can’t play TAK files.',
  tta: 'Chrome can’t play TTA files.',
  dsf: 'Chrome can’t play DSD (DSF) files.',
  dff: 'Chrome can’t play DSD (DFF) files.',
  m4p: 'This is an Apple DRM-protected file, so Chrome can’t play it.',
  mid: 'Chrome can’t play MIDI files.',
  midi: 'Chrome can’t play MIDI files.',
  ra: 'Chrome can’t play RealAudio files.',
  rm: 'Chrome can’t play RealMedia files.',
  amr: 'Chrome can’t play AMR files.',
  mpc: 'Chrome can’t play Musepack files.',
  shn: 'Chrome can’t play Shorten files.',
  ac3: 'Chrome can’t play AC3 files.',
  dts: 'Chrome can’t play DTS files.',
};

const NOT_AUDIO = new Set([
  'jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp', 'tif', 'tiff', 'heic', 'avif',
  'cue', 'm3u', 'm3u8', 'pls', 'nfo', 'txt', 'log', 'db', 'ini', 'sfk', 'asd',
  'lnk', 'url', 'pdf', 'zip', 'rar', '7z', 'xml', 'json', 'html', 'htm',
  'ds_store', 'ico', 'svg', 'lrc', 'srt', 'csv', 'dat', 'bak', 'tmp', 'part',
  'jpg_large', 'accurip', 'ffp',
]);

const UNPLAYABLE_MIME = /(?:wma|asf|ape|monkeysaudio|dsd|dsf|dff|x-mpegurl|playlist)/i;

export function extensionOf(name) {
  const base = String(name || '').split(/[/\\]/).pop() || '';
  const match = base.match(/\.([a-z0-9]+)$/i);
  return match ? match[1].toLowerCase() : '';
}

export function relativePath(file) {
  const rel = (file && (file.webkitRelativePath || file._relativePath)) || file?.name || '';
  return String(rel).replace(/\\/g, '/').replace(/^\/+/, '') || 'audio';
}

export function stampPath(file, path) {
  const rel = String(path || file.name || 'audio').replace(/\\/g, '/');
  try {
    Object.defineProperty(file, 'webkitRelativePath', { value: rel, configurable: true });
  } catch {
    try { file._relativePath = rel; } catch { /* ignore */ }
  }
  return file;
}

/** Stable resume identity: folder path, file name, and size. Not lastModified. */
export function resumeKey(path, name, size) {
  const cleanPath = String(path || name || '').replace(/\\/g, '/');
  const cleanName = String(name || cleanPath.split('/').pop() || '');
  return `${cleanPath}\0${cleanName}\0${Number(size) || 0}`;
}

export function fileResumeKey(file, byteLength) {
  const path = relativePath(file);
  const name = file?.name || path.split('/').pop() || '';
  const size = Number.isFinite(byteLength) ? byteLength : (file?.size || 0);
  return resumeKey(path, name, size);
}

export function songResumeKey(song) {
  const path = song?.path || song?.filename || '';
  const name = song?.filename || String(path).split('/').pop() || '';
  return resumeKey(path, name, song?.size || 0);
}

export function fileIdentity(file, byteLength) {
  return fileResumeKey(file, byteLength);
}

export function folderOf(file) {
  const parts = relativePath(file).split('/').filter(Boolean);
  if (parts.length <= 1) return '';
  return parts.slice(0, -1).join('/');
}

/**
 * @returns {{ accept: boolean, mime: string, reason: string }}
 * `accept` false means the file should be reported, not imported.
 */
export function decideAudio(file) {
  const name = file?.name || relativePath(file);
  const ext = extensionOf(name);
  const type = String(file?.type || '').toLowerCase();

  if (ext && UNPLAYABLE[ext]) return { accept: false, mime: '', reason: UNPLAYABLE[ext] };
  if (ext && NOT_AUDIO.has(ext)) return { accept: false, mime: '', reason: `This isn’t an audio file (.${ext}).` };
  if (type && UNPLAYABLE_MIME.test(type) && !PLAYABLE[ext]) {
    return { accept: false, mime: '', reason: 'Chrome can’t play this audio format.' };
  }
  if (PLAYABLE[ext]) return { accept: true, mime: PLAYABLE[ext], reason: '' };
  if (type.startsWith('audio/') || type === 'video/mp4' || type === 'application/ogg') {
    const mime = type === 'video/mp4' ? 'audio/mp4' : type;
    return { accept: true, mime, reason: '' };
  }
  if (!ext) return { accept: false, mime: '', reason: 'This isn’t an audio file (no extension Chrome recognizes).' };
  return { accept: false, mime: '', reason: `Chrome can’t play .${ext} files.` };
}

export function looksDRMProtected(bytes, ext) {
  if (!bytes || !bytes.length) return false;
  if (ext !== 'm4a' && ext !== 'm4b' && ext !== 'm4p' && ext !== 'mp4' && ext !== 'aac') return false;
  const head = bytes.subarray(0, Math.min(bytes.length, 512 * 1024));
  const text = latin1(head);
  return text.includes('sinf') || text.includes('pssh') || text.includes('odrm');
}

function latin1(bytes) {
  let out = '';
  const step = 0x8000;
  for (let i = 0; i < bytes.length; i += step) {
    out += String.fromCharCode(...bytes.subarray(i, i + step));
  }
  return out;
}

export function isStorageFull(err) {
  const name = err?.name || '';
  const message = String(err?.message || '');
  return name === 'QuotaExceededError' || /quota|no space left|disk full|enospc|not enough free space/i.test(message);
}

export function isTransientIOError(err) {
  if (!err || isStorageFull(err)) return false;
  const name = err.name || '';
  return name === 'NotReadableError'
    || name === 'NotFoundError'
    || name === 'InvalidStateError'
    || name === 'UnknownError'
    || name === 'NetworkError'
    || name === 'AbortError'
    || name === 'NoModificationAllowedError'
    || name === 'TimeoutError'
    || name === 'TypeError';
}

export function explainIOError(err) {
  const name = err?.name || 'Error';
  const message = String(err?.message || '');
  let summary = 'Couldn’t copy this file into the app.';
  if (name === 'NotReadableError' || /notreadable|could not be read|permission/i.test(message)) {
    summary = 'The phone couldn’t read the file.';
  } else if (isStorageFull(err)) {
    summary = 'Phone storage is full.';
  } else if (name === 'NotFoundError') {
    summary = 'The file disappeared before it could be copied.';
  } else if (name === 'InvalidStateError') {
    summary = 'The phone lost track of this file.';
  } else if (name === 'NotAllowedError' || name === 'NoModificationAllowedError' || name === 'SecurityError') {
    summary = 'The phone blocked saving this file.';
  } else if (name === 'UnknownError') {
    summary = 'The phone rejected the copy.';
  } else if (name === 'DataCloneError') {
    summary = 'The browser wouldn’t copy this file into the app.';
  } else if (name === 'StallError' || /didn’t deliver|didn't deliver|online-only|cloud storage/i.test(message)) {
    summary = 'The phone didn’t deliver this file (it may be online-only or in cloud storage).';
  } else if (name === 'AbortError') {
    summary = 'Saving this file was interrupted.';
  } else if (/empty/i.test(message)) {
    summary = 'This file is empty (0 bytes).';
  } else if (/protected|drm/i.test(message)) {
    summary = 'This file is DRM-protected, so Chrome can’t play it.';
  } else if (/did not stick|empty copy/i.test(message)) {
    summary = 'The saved copy was empty, so it wasn’t kept.';
  }
  return { summary, name, message };
}

export function describeIOError(err) {
  return explainIOError(err).summary;
}

export function folderStats(files) {
  const folders = new Set();
  let nested = 0;
  for (const file of files) {
    const folder = folderOf(file);
    if (folder) {
      nested += 1;
      folders.add(folder);
    } else {
      folders.add('');
    }
  }
  return { folderCount: [...folders].filter(Boolean).length, nestedFiles: nested, topLevel: files.length - nested };
}

function readAllEntries(directory) {
  const reader = directory.createReader();
  return new Promise((resolve, reject) => {
    const all = [];
    const read = () => {
      reader.readEntries((batch) => {
        if (!batch || !batch.length) resolve(all);
        else {
          all.push(...batch);
          read();
        }
      }, reject);
    };
    read();
  });
}

/** Walk FileSystemEntry / webkitGetAsEntry nodes, including every nested folder. */
export async function walkEntries(entries, onFound) {
  const out = [];
  async function walk(entry, path) {
    if (!entry) return;
    if (entry.isFile) {
      const file = await new Promise((resolve, reject) => entry.file(resolve, reject));
      stampPath(file, `${path}${file.name}`);
      out.push(file);
      if (onFound) onFound(out.length, relativePath(file));
      return;
    }
    if (entry.isDirectory) {
      const prefix = `${path}${entry.name}/`;
      const children = await readAllEntries(entry);
      for (const child of children) await walk(child, prefix);
    }
  }
  for (const entry of entries || []) await walk(entry, '');
  return out;
}

/** File System Access directory handle. Recurses every subfolder. */
export async function walkDirectoryHandle(handle, path = '', onFound, state) {
  const prefix = path || `${handle.name}/`;
  const box = state || { n: 0 };
  const out = [];
  const iterator = handle.entries ? handle.entries() : handle.values();
  for await (const item of iterator) {
    const child = Array.isArray(item) ? item[1] : item;
    const name = Array.isArray(item) ? item[0] : child.name;
    if (!child) continue;
    if (child.kind === 'directory') {
      const nested = await walkDirectoryHandle(child, `${prefix}${name}/`, onFound, box);
      out.push(...nested);
    } else if (child.kind === 'file' || child.getFile) {
      const file = await child.getFile();
      stampPath(file, `${prefix}${file.name}`);
      out.push(file);
      box.n += 1;
      if (onFound) onFound(box.n, relativePath(file));
    }
  }
  return out;
}

export function mergeFileLists(...lists) {
  const seen = new Set();
  const out = [];
  for (const list of lists) {
    for (const file of list || []) {
      const key = `${relativePath(file)}\0${file.size || 0}\0${file.lastModified || 0}\0${file.name || ''}`;
      if (seen.has(key)) continue;
      seen.add(key);
      out.push(file);
    }
  }
  return out;
}
