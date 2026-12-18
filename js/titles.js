// Display-only cleanup. Stored tags and filenames stay as they were imported.

const NOISE = [
  /\s*[\[(]\s*official\s+music\s+video\s*[\])]/gi,
  /\s*[\[(]\s*official\s+lyric\s+video\s*[\])]/gi,
  /\s*[\[(]\s*official\s+audio\s*[\])]/gi,
  /\s*[\[(]\s*official\s+video\s*[\])]/gi,
  /\s*[\[(]\s*lyric\s+video\s*[\])]/gi,
  /\s*[\[(]\s*lyrics?\s*[\])]/gi,
  /\s*[\[(]\s*audio\s*[\])]/gi,
  /\s*[\[(]\s*hd\s*[\])]/gi,
  /\s*[\[(]\s*visualizer\s*[\])]/gi,
  /\s*[-–—|]\s*youtube\b/gi,
];

export function cleanTrackText(value) {
  let text = String(value || '').replace(/\.(mp3|m4a|mp4|m4b|flac|wav|aac|ogg|oga|opus|webm|aiff|aif)$/i, '');
  let prev = '';
  while (text !== prev) {
    prev = text;
    for (const pattern of NOISE) {
      pattern.lastIndex = 0;
      text = text.replace(pattern, ' ');
    }
    text = unwrapUnderscores(text);
    text = text.replace(/\s{2,}/g, ' ').trim();
    text = text.replace(/^(?:[-–—|]\s*)+|(?:\s*[-–—|])+$/g, '').trim();
  }
  return unwrapUnderscores(text).trim();
}

function unwrapUnderscores(value) {
  const trimmed = String(value || '').trim();
  const wrapped = trimmed.startsWith('_') || trimmed.endsWith('_');
  const bare = trimmed.replace(/^_+|_+$/g, '').trim();
  if (!wrapped) return bare;
  return bare.replace(/_/g, ' ').replace(/\s{2,}/g, ' ').trim();
}

const MISSING = new Set(['', 'unknown', 'unknown artist', '<unknown>', '<unknown artist>', 'null']);

export function splitArtistTitle(value) {
  let text = cleanTrackText(value);
  text = text.replace(/^\d{1,3}\s*[-._)]\s+/, '');
  return splitCore(text) || splitCore(text.replace(/_/g, ' ').replace(/\s{2,}/g, ' ').trim());
}

function splitCore(text) {
  const match = text.match(/^(.+?)\s+[-–—]\s+(.+)$/);
  if (!match) return null;
  const artist = match[1].trim();
  const title = cleanTrackText(match[2]);
  if (!artist || !title || MISSING.has(artist.toLowerCase())) return null;
  return { artist, title };
}

function unknownArtist(artist) {
  return MISSING.has(String(artist || '').trim().toLowerCase());
}

export function displayFields(song, clean = true) {
  const rawTitle = String(song?.title || '');
  const rawArtist = String(song?.artist || '');
  const rawAlbum = String(song?.album || '');
  const filename = String(song?.filename || '');
  if (!clean) return { title: rawTitle, artist: rawArtist, album: rawAlbum };
  let title = cleanTrackText(rawTitle);
  let artist = unknownArtist(rawArtist) ? '' : cleanTrackText(rawArtist);
  if (!artist) {
    const fromTitle = splitArtistTitle(rawTitle);
    const fromFile = splitArtistTitle(filename);
    if (fromTitle) {
      artist = fromTitle.artist;
      title = fromTitle.title;
    } else if (fromFile) {
      artist = fromFile.artist;
      if (!title) title = fromFile.title;
    }
  }
  if (/^youtube$/i.test(title)) {
    const fromFile = splitArtistTitle(filename);
    const cleanedFile = cleanTrackText(filename);
    if (fromFile && !/^youtube$/i.test(fromFile.title)) title = fromFile.title;
    else if (cleanedFile && !/^youtube$/i.test(cleanedFile)) title = cleanedFile;
    if (!artist && fromFile) artist = fromFile.artist;
  }
  if (!title) title = cleanTrackText(filename) || rawTitle || 'Unknown';
  if (!artist) artist = 'Unknown artist';
  const album = cleanTrackText(rawAlbum) || rawAlbum;
  return { title, artist, album };
}
