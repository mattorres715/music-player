import { APP_VERSION } from './version.js';
import { readMetadata } from './id3.js';
import * as opfs from './opfs.js';
import * as db from './db.js';
import { albumKeyOf, buildIndex, norm, searchLibrary } from './library.js';
import {
  decideAudio, explainIOError, fileResumeKey, folderOf, folderStats, isStorageFull, isTransientIOError, looksDRMProtected,
  mergeFileLists, relativePath, songResumeKey, walkDirectoryHandle, walkEntries,
} from './files.js';
import { displayFields } from './titles.js';
import { hardTimeoutMs, stallLimitMs, watchJob } from './deadline.js';
import { createPlayer } from './player.js';
import { createVirtual } from './virtual.js';

const $ = (id) => document.getElementById(id);
const main = $('main');
const sticky = $('sticky');
const view = $('view');
const audio = $('player-audio');
function mediaEl() {
  return player?.media || audio;
}
const fileInput = $('file-input');
const dirInput = $('dir-input');

const S = {
  view: { name: 'home' },
  stack: [],
  tab: 'home',
  chip: 'songs',
  query: '',
  songSort: 'title',
  npOpen: false,
  virtual: null,
  storage: { usage: 0, quota: 0 },
  persisted: false,
  libraryRestored: 0,
  cleanTitles: true,
  retryFiles: [],
  cancelImport: false,
};

let songs = [];
let playlists = [];
let index = buildIndex([]);
let fileKeys = new Set();
let artKeySet = new Set();
let player = null;
let importing = false;
let picksCache = null;
let picksStamp = -1;
let queueVirtual = null;
let wide = window.matchMedia('(min-width: 720px)').matches;
const artUrls = new Map();
const artInflight = new Map();
const glowCache = new Map();
let pinnedKey = '';

const ic = (id, cls = 'ic') => `<svg class="${cls}" width="24" height="24" aria-hidden="true"><use href="#${id}"></use></svg>`;
const eqHtml = () => '<span class="eq" aria-hidden="true"><i></i><i></i><i></i></span>';

function esc(s) {
  return String(s ?? '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
  }[c]));
}

function fmt(t) {
  if (!Number.isFinite(t) || t < 0) t = 0;
  const s = Math.floor(t);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const ss = String(s % 60).padStart(2, '0');
  if (h) return `${h}:${String(m).padStart(2, '0')}:${ss}`;
  return `${m}:${ss}`;
}

function formatBytes(n) {
  if (!n) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let i = 0;
  let v = n;
  while (v >= 1024 && i < units.length - 1) { v /= 1024; i += 1; }
  const digits = v >= 10 || i === 0 ? 0 : 1;
  return `${v.toFixed(digits)} ${units[i]}`;
}

function hue(str) {
  let h = 2166136261;
  const s = String(str || '');
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return (h >>> 0) % 360;
}

function artHtml(artKey, seed, cls) {
  const h = hue(seed || artKey || 'music');
  const note = '<svg class="ph-note" viewBox="0 0 24 24" aria-hidden="true"><use href="#i-note"></use></svg>';
  if (!artKey) return `<div class="ph ${cls}" style="--h:${h}">${note}</div>`;
  return `<div class="ph ${cls}" style="--h:${h}">${note}<img alt="" decoding="async" draggable="false" data-art="${esc(artKey)}"></div>`;
}

let toastTimer = 0;
function toast(msg) {
  const el = $('toast');
  el.textContent = msg;
  el.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.hidden = true; }, 2600);
}

function shown(song) {
  if (!song || S.cleanTitles === false) return song;
  const d = displayFields(song, true);
  const albumArtist = String(song.albumArtist || '').trim();
  const albumArtistUnknown = !albumArtist || /^unknown(?: artist)?$/i.test(albumArtist);
  return {
    ...song,
    title: d.title,
    artist: d.artist,
    album: d.album || song.album,
    albumArtist: albumArtistUnknown ? d.artist : song.albumArtist,
  };
}

function reindex() {
  index = buildIndex(songs, shown);
  fileKeys = new Set();
  for (const song of songs) {
    fileKeys.add(songResumeKey(song));
    if (song.fileKey) fileKeys.add(song.fileKey);
  }
  artKeySet = new Set(songs.map((s) => s.artKey).filter(Boolean));
}

function quickPicks() {
  if (!picksCache || picksStamp !== songs.length) {
    const copy = songs.slice();
    for (let i = copy.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [copy[i], copy[j]] = [copy[j], copy[i]];
    }
    picksCache = copy.slice(0, 12);
    picksStamp = songs.length;
  }
  return picksCache;
}

function sortedSongs() {
  const list = songs.slice();
  const name = (song) => shown(song);
  if (S.songSort === 'recent') list.sort((a, b) => (b.addedAt || 0) - (a.addedAt || 0));
  else if (S.songSort === 'artist') {
    list.sort((a, b) => name(a).artist.localeCompare(name(b).artist, undefined, { sensitivity: 'base', numeric: true })
      || name(a).title.localeCompare(name(b).title, undefined, { sensitivity: 'base', numeric: true }));
  } else {
    list.sort((a, b) => name(a).title.localeCompare(name(b).title, undefined, { sensitivity: 'base', numeric: true })
      || name(a).artist.localeCompare(name(b).artist, undefined, { sensitivity: 'base', numeric: true }));
  }
  return list;
}

function contextIds() {
  const v = S.view;
  if (v.name === 'album') return index.albums.get(v.key)?.songIds?.slice() || [];
  if (v.name === 'artist') return index.artists.get(v.id)?.songIds?.slice() || [];
  if (v.name === 'playlist') {
    const pl = playlists.find((p) => p.id === v.id);
    return pl ? pl.songIds.filter((id) => index.byId.has(id)) : [];
  }
  if (v.name === 'explore') return searchLibrary(index, S.query).songs.map((s) => s.id);
  if (v.name === 'library' && S.chip === 'songs') return sortedSongs().map((s) => s.id);
  if (v.name === 'home') return index.recent.map((s) => s.id);
  return songs.map((s) => s.id);
}

function isLiked(id) {
  const pl = playlists.find((p) => p.id === 'liked');
  return !!pl && pl.songIds.includes(id);
}

function urlInUse(url) {
  return !!document.querySelector(`img[src="${url}"]`);
}

function trimArt() {
  if (artUrls.size <= 160) return;
  for (const key of [...artUrls.keys()]) {
    if (artUrls.size <= 160) break;
    if (key === pinnedKey) continue;
    const url = artUrls.get(key);
    if (urlInUse(url)) continue;
    URL.revokeObjectURL(url);
    artUrls.delete(key);
  }
}

async function artURL(key) {
  if (!key) return null;
  if (artUrls.has(key)) {
    const url = artUrls.get(key);
    artUrls.delete(key);
    artUrls.set(key, url);
    return url;
  }
  if (artInflight.has(key)) return artInflight.get(key);
  const job = (async () => {
    const rec = await db.getArt(key);
    if (!rec?.blob) return null;
    const url = URL.createObjectURL(rec.blob);
    artUrls.set(key, url);
    trimArt();
    return url;
  })();
  artInflight.set(key, job);
  try { return await job; } finally { artInflight.delete(key); }
}

async function fillArt(img) {
  const key = img.dataset.art;
  if (!key || img.dataset.got === '1') return;
  img.dataset.got = '1';
  const url = await artURL(key);
  if (!url || !img.isConnected || img.dataset.art !== key) return;
  img.src = url;
  img.parentElement?.classList.add('has-art');
}

const artObserver = new IntersectionObserver((entries) => {
  for (const entry of entries) {
    if (!entry.isIntersecting) continue;
    artObserver.unobserve(entry.target);
    fillArt(entry.target);
  }
}, { root: null, rootMargin: '280px' });

function hydrate(root) {
  if (!root) return;
  root.querySelectorAll('img[data-art]').forEach((img) => {
    if (img.dataset.got === '1') return;
    const rect = img.getBoundingClientRect();
    const vh = window.innerHeight || 800;
    if (rect.bottom > -240 && rect.top < vh + 240) fillArt(img);
    else artObserver.observe(img);
  });
}

function songRow(song, opts = {}) {
  if (!song) return '';
  const view = shown(song);
  const on = song.id === player?.currentId ? ' on' : '';
  const ctx = opts.ctx ? ` data-ctx="${esc(opts.ctx)}"` : '';
  const visual = opts.track
    ? `<span class="trk"><span class="num">${song.track ? esc(String(song.track)) : '–'}</span>${eqHtml()}</span>`
    : `<span class="visual">${artHtml(song.artKey, view.album || view.title, 'thumb')}${eqHtml()}</span>`;
  const sub = opts.track && view.artist ? esc(view.artist) : esc(view.artist || '');
  const dur = opts.duration ? `<span class="dur">${song.duration ? fmt(song.duration) : ''}</span>` : '';
  return `<div class="song${on}" data-song="${song.id}">
    <button class="song-main" data-act="play-song" data-id="${song.id}"${ctx}>
      ${visual}
      <span class="meta"><span class="t">${esc(view.title)}</span>${sub ? `<span class="s">${sub}</span>` : ''}</span>
    </button>
    ${dur}
    <button class="icon-btn" data-act="song-menu" data-id="${song.id}" aria-label="More options for ${esc(view.title)}">${ic('i-more')}</button>
  </div>`;
}

function albumCard(album) {
  return `<button class="acard" data-act="open-album" data-key="${encodeURIComponent(album.key)}">
    ${artHtml(album.artKey, album.name, 'cover')}
    <span class="t clamp2">${esc(album.name)}</span>
    <span class="s clamp1">${esc(album.artist)}</span>
  </button>`;
}

function artistCard(artist) {
  return `<button class="acard artist" data-act="open-artist" data-artist="${encodeURIComponent(artist.id)}">
    ${artHtml(artist.artKey, artist.name, 'cover round')}
    <span class="t clamp2 center">${esc(artist.name)}</span>
  </button>`;
}

function songCard(song, ctx) {
  const view = shown(song);
  return `<button class="acard" data-act="play-song" data-id="${song.id}" data-ctx="${esc(ctx)}">
    ${artHtml(song.artKey, view.album || view.title, 'cover')}
    <span class="t clamp2">${esc(view.title)}</span>
    <span class="s clamp1">${esc(view.artist)}</span>
  </button>`;
}

function destroyVirtual() {
  if (S.virtual) {
    S.virtual.destroy();
    S.virtual = null;
  }
}

function mountList(list, opts) {
  const host = $('vhost');
  if (!list.length) {
    host.innerHTML = `<div class="empty small"><p>${opts.empty || 'Nothing here yet.'}</p></div>`;
    host.style.height = 'auto';
    return;
  }
  S.virtual = createVirtual({
    scrollEl: main,
    host,
    getMetrics: () => {
      const w = host.clientWidth || main.clientWidth || 360;
      const cols = opts.cols ? opts.cols(w) : 1;
      const rowHeight = opts.rowHeight ? opts.rowHeight(w, cols) : 64;
      return {
        count: list.length,
        cols,
        rowHeight,
        stamp: `${list.length}:${cols}:${Math.round(rowHeight)}`,
        onPaint: hydrate,
      };
    },
    renderItem: (i) => opts.render(list[i], i),
  });
}

function gridMetrics(lines) {
  return (w, cols) => {
    const gap = 12;
    const pad = 32;
    const art = Math.max(96, (w - pad - gap * (cols - 1)) / cols);
    return Math.round(art + (lines === 1 ? 48 : 82));
  };
}

function showView({ scroll = true } = {}) {
  destroyVirtual();
  renderSticky();
  renderBody();
  if (scroll) main.scrollTop = 0;
  paintTabs();
}

function renderSticky() {
  const v = S.view;
  if (v.name === 'home') {
    sticky.innerHTML = `<div class="top"><div class="brand"><span class="brand-mark">${ic('i-note', 'ic sm')}</span> Music</div>
      <button class="icon-btn" data-act="add" aria-label="Add music">${ic('i-add')}</button></div>`;
    return;
  }
  if (v.name === 'explore') {
    sticky.innerHTML = `<div class="top search-top"><label class="search">${ic('i-search', 'ic search-ic')}
      <input id="q" type="search" placeholder="Search songs, albums, artists" autocomplete="off" enterkeyhint="search" value="${esc(S.query)}" aria-label="Search"></label></div>`;
    const input = $('q');
    input.addEventListener('input', () => {
      S.query = input.value;
      renderBody();
    });
    return;
  }
  if (v.name === 'library') {
    const chips = [['songs', 'Songs'], ['albums', 'Albums'], ['artists', 'Artists'], ['playlists', 'Playlists']];
    sticky.innerHTML = `<div class="top"><h1>Library</h1><div class="top-actions">
        <button class="pill solid sm" data-act="add">Add music</button>
        <button class="icon-btn" data-act="settings" aria-label="Settings">${ic('i-gear')}</button>
      </div></div>
      <div class="chips">${chips.map(([id, label]) => `<button class="chip${S.chip === id ? ' on' : ''}" data-act="chip" data-chip="${id}" aria-pressed="${S.chip === id}">${label}</button>`).join('')}</div>`;
    return;
  }
  const titles = { settings: 'Settings', album: '', artist: '', playlist: '' };
  sticky.innerHTML = `<div class="top"><button class="icon-btn" data-act="back" aria-label="Back">${ic('i-back')}</button><div class="top-title">${esc(titles[v.name] || '')}</div></div>`;
}

function renderBody() {
  destroyVirtual();
  const v = S.view;
  if (v.name === 'home') renderHome();
  else if (v.name === 'explore') renderExplore();
  else if (v.name === 'library') renderLibrary();
  else if (v.name === 'album') renderAlbum(v.key);
  else if (v.name === 'artist') renderArtist(v.id);
  else if (v.name === 'playlist') renderPlaylist(v.id);
  else if (v.name === 'settings') renderSettings();
}

function emptyLibrary() {
  return `<div class="empty"><div class="empty-mark">${ic('i-note', 'ic xl')}</div>
    <h2>Add your music</h2>
    <p>Songs stay on this device and play offline, with the screen off.</p>
    <button class="pill solid" data-act="add">Add music</button></div>`;
}

function screenWidth() {
  return Math.round(window.visualViewport?.width || window.innerWidth || document.documentElement.clientWidth || 390);
}

function statusHtml() {
  const parts = [];
  if (S.libraryLoss) parts.push(`<p class="loss">${esc(S.libraryLoss)}</p>`);
  if (S.libraryRestored) parts.push(`<p class="resume-note">Restored ${S.libraryRestored} songs from the file-storage copy. The song list in the database was empty.</p>`);
  if (S.importNote) parts.push(`<p class="resume-note">Import stopped at ${S.importNote.done} of ${S.importNote.total}. Choose the same folder to continue. Songs already copied are skipped.</p>`);
  if (!S.persisted && !S.libraryLoss) parts.push('<p class="loss">Persistent storage is off. Android can delete this music when the phone is low on space.</p>');
  return parts.join('');
}

function renderHome() {
  const resume = statusHtml();
  if (!songs.length) { view.innerHTML = resume + emptyLibrary(); return; }
  const recent = index.recent.slice(0, 12);
  const picks = quickPicks().slice(0, screenWidth() >= 720 ? 12 : 8);
  const albums = index.albumList.slice(0, 24);
  const artists = index.artistList.slice(0, 24);
  view.innerHTML = `
    ${resume}
    <section><div class="sec-h"><h2>Recently added</h2></div><div class="hrow">${recent.map((s) => songCard(s, 'recent')).join('')}</div></section>
    <section><div class="sec-h"><h2>Quick picks</h2><button class="icon-round" data-act="shuffle-all" aria-label="Shuffle library">${ic('i-play')}</button></div>
      <div class="qp">${picks.map((s) => `<div class="qp-cell">${songRow(s, { ctx: 'picks' })}</div>`).join('')}</div></section>
    <section><div class="sec-h"><h2>Albums</h2><button class="textbtn" data-act="see" data-chip="albums">See all</button></div>
      <div class="hrow">${albums.map(albumCard).join('')}</div></section>
    <section><div class="sec-h"><h2>Artists</h2><button class="textbtn" data-act="see" data-chip="artists">See all</button></div>
      <div class="hrow">${artists.map(artistCard).join('')}</div></section>`;
  hydrate(view);
}

function renderExplore() {
  const q = S.query.trim();
  if (!q) {
    const liked = playlists.find((p) => p.id === 'liked');
    const n = liked ? liked.songIds.filter((id) => index.byId.has(id)).length : 0;
    view.innerHTML = `<div class="explore-hint"><h2>Search your library</h2><p>Find songs, albums, and artists stored on this device.</p></div>
      ${n ? `<button class="pl-row" data-act="open-playlist" data-pl="liked">${artHtml('', 'liked', 'thumb liked-ph')}<span class="meta"><span class="t">Liked songs</span><span class="s">${n} song${n === 1 ? '' : 's'}</span></span></button>` : ''}`;
    return;
  }
  const result = searchLibrary(index, q);
  if (!result.songs.length && !result.albums.length && !result.artists.length) {
    view.innerHTML = `<div class="empty small"><h2>No matches</h2><p>Nothing in your library matches “${esc(q)}”.</p></div>`;
    return;
  }
  const albums = result.albums.slice(0, 12).map(albumCard).join('');
  const artists = result.artists.slice(0, 12).map(artistCard).join('');
  view.innerHTML = `<div class="page">
      ${artists ? `<h3 class="group-label">Artists</h3><div class="hrow">${artists}</div>` : ''}
      ${albums ? `<h3 class="group-label">Albums</h3><div class="hrow">${albums}</div>` : ''}
      ${result.songs.length ? `<h3 class="group-label">Songs</h3><div id="vhost" class="vhost"></div>` : ''}
    </div>`;
  hydrate(view);
  if (result.songs.length) {
    mountList(result.songs, { render: (song) => songRow(song) });
  }
}

function renderLibrary() {
  const note = statusHtml();
  if (!songs.length && S.chip !== 'playlists') { view.innerHTML = note + emptyLibrary(); return; }
  if (S.chip === 'songs') {
    const list = sortedSongs();
    view.innerHTML = `<div class="page">${note}<div class="sortbar">
        <button data-act="sort" data-sort="title" class="${S.songSort === 'title' ? 'on' : ''}">A–Z</button>
        <button data-act="sort" data-sort="artist" class="${S.songSort === 'artist' ? 'on' : ''}">Artist</button>
        <button data-act="sort" data-sort="recent" class="${S.songSort === 'recent' ? 'on' : ''}">Recent</button>
        <span class="spacer"></span>
        <button data-act="shuffle-all">Shuffle</button>
      </div><div id="vhost" class="vhost"></div></div>`;
    mountList(list, {
      cols: (w) => (w >= 720 ? 2 : 1),
      render: (song) => songRow(song),
      empty: 'No songs yet.',
    });
    return;
  }
  if (S.chip === 'albums') {
    view.innerHTML = `<div class="page"><div id="vhost" class="vhost grid"></div></div>`;
    mountList(index.albumList, {
      cols: (w) => (w >= 1100 ? 6 : w >= 720 ? 4 : 2),
      rowHeight: gridMetrics(2),
      render: (album) => albumCard(album),
      empty: 'No albums yet.',
    });
    return;
  }
  if (S.chip === 'artists') {
    view.innerHTML = `<div class="page"><div id="vhost" class="vhost grid"></div></div>`;
    mountList(index.artistList, {
      cols: (w) => (w >= 1100 ? 6 : w >= 720 ? 4 : 2),
      rowHeight: gridMetrics(1),
      render: (artist) => artistCard(artist),
      empty: 'No artists yet.',
    });
    return;
  }
  renderPlaylistIndex();
}

function renderPlaylistIndex() {
  const lists = playlists.slice().sort((a, b) => (a.system === b.system ? a.name.localeCompare(b.name) : a.system ? -1 : 1));
  view.innerHTML = `<div class="page plist"><button class="pl-create" data-act="new-playlist">${ic('i-add')} New playlist</button>
    ${lists.map((pl) => {
      const ids = pl.songIds.filter((id) => index.byId.has(id));
      const first = ids.map((id) => index.byId.get(id)).find((s) => s?.artKey);
      const art = pl.system
        ? `<div class="ph thumb liked-ph">${ic('i-thumb')}</div>`
        : artHtml(first?.artKey || '', pl.name, 'thumb');
      return `<button class="pl-row" data-act="open-playlist" data-pl="${pl.id}">${art}<span class="meta"><span class="t">${esc(pl.name)}</span><span class="s">${ids.length} song${ids.length === 1 ? '' : 's'}</span></span></button>`;
    }).join('')}</div>`;
  hydrate(view);
}

function renderAlbum(key) {
  const album = index.albums.get(key);
  if (!album) { view.innerHTML = `<div class="empty small"><h2>Album unavailable</h2></div>`; return; }
  const tracks = album.songIds.map((id) => index.byId.get(id)).filter(Boolean);
  const secs = tracks.reduce((n, s) => n + (s.duration || 0), 0);
  const artistId = norm(album.artist);
  const artistBtn = index.artists.has(artistId)
    ? `<button class="link" data-act="open-artist" data-artist="${encodeURIComponent(artistId)}">${esc(album.artist)}</button>`
    : esc(album.artist);
  view.innerHTML = `<div class="page"><div class="hero">
      ${artHtml(album.artKey, album.name, 'hero-art')}
      <div class="hero-copy">
        <h1>${esc(album.name)}</h1>
        <p>${artistBtn}${album.year ? ` · ${esc(album.year)}` : ''}</p>
        <p class="s">${tracks.length} song${tracks.length === 1 ? '' : 's'}${secs ? ` · ${fmt(secs)}` : ''}</p>
        <div class="actions">
          <button class="pill solid" data-act="play-context" data-mode="order">${ic('i-play')} Play</button>
          <button class="pill" data-act="play-context" data-mode="shuffle">${ic('i-shuffle')} Shuffle</button>
        </div>
      </div>
    </div><div id="vhost" class="vhost"></div></div>`;
  hydrate(view);
  mountList(tracks, { render: (song) => songRow(song, { track: true, duration: true }) });
}

function renderArtist(id) {
  const artist = index.artists.get(id);
  if (!artist) { view.innerHTML = `<div class="empty small"><h2>Artist unavailable</h2></div>`; return; }
  const albums = artist.albumKeys.map((key) => index.albums.get(key)).filter(Boolean);
  const tracks = artist.songIds.map((sid) => index.byId.get(sid)).filter(Boolean);
  view.innerHTML = `<div class="page"><div class="hero">
      ${artHtml(artist.artKey, artist.name, 'hero-art round')}
      <div class="hero-copy">
        <h1>${esc(artist.name)}</h1>
        <p class="s">${tracks.length} song${tracks.length === 1 ? '' : 's'} · ${albums.length} album${albums.length === 1 ? '' : 's'}</p>
        <div class="actions">
          <button class="pill solid" data-act="play-context" data-mode="order">${ic('i-play')} Play</button>
          <button class="pill" data-act="play-context" data-mode="shuffle">${ic('i-shuffle')} Shuffle</button>
        </div>
      </div>
    </div>
    ${albums.length ? `<h3 class="group-label">Albums</h3><div class="hrow">${albums.map(albumCard).join('')}</div>` : ''}
    <h3 class="group-label">Songs</h3>
    <div id="vhost" class="vhost"></div></div>`;
  hydrate(view);
  mountList(tracks, { render: (song) => songRow(song, { duration: true }) });
}

function renderPlaylist(id) {
  const pl = playlists.find((p) => p.id === id);
  if (!pl) { view.innerHTML = `<div class="empty small"><h2>Playlist unavailable</h2></div>`; return; }
  const tracks = pl.songIds.map((sid) => index.byId.get(sid)).filter(Boolean);
  const first = tracks.find((s) => s.artKey);
  const art = pl.system
    ? `<div class="ph hero-art liked-ph">${ic('i-thumb', 'ic xl')}</div>`
    : artHtml(first?.artKey || '', pl.name, 'hero-art');
  const manage = pl.system ? '' : `<button class="icon-btn" data-act="playlist-menu" data-pl="${pl.id}" aria-label="Playlist options">${ic('i-more')}</button>`;
  view.innerHTML = `<div class="page"><div class="hero">
      ${art}
      <div class="hero-copy">
        <h1>${esc(pl.name)}</h1>
        <p class="s">${tracks.length} song${tracks.length === 1 ? '' : 's'}</p>
        <div class="actions">
          <button class="pill solid" data-act="play-context" data-mode="order" ${tracks.length ? '' : 'disabled'}>${ic('i-play')} Play</button>
          <button class="pill" data-act="play-context" data-mode="shuffle" ${tracks.length ? '' : 'disabled'}>${ic('i-shuffle')} Shuffle</button>
          ${manage}
        </div>
      </div>
    </div><div id="vhost" class="vhost"></div></div>`;
  hydrate(view);
  mountList(tracks, {
    render: (song) => songRow(song, { duration: true }),
    empty: pl.system ? 'Tap the thumb on a song to save it here.' : 'Use the menu on any song to add it here.',
  });
}

async function refreshStorage() {
  S.storage = await db.storageEstimate();
  S.persisted = await db.isPersisted();
}

function renderSettings() {
  const bytes = songs.reduce((n, s) => n + (s.size || 0), 0);
  const quota = S.storage.quota || 0;
  const usage = S.storage.usage || 0;
  const free = quota > usage ? quota - usage : 0;
  const pct = quota ? Math.round((100 * usage) / quota) : null;
  const low = quota && (free < 200 * 1024 * 1024 || usage / quota > 0.9);
  view.innerHTML = `<div class="page settings">
    <section>
      <h2>Storage</h2>
      <p>${songs.length} song${songs.length === 1 ? '' : 's'} · ${formatBytes(bytes)} of audio in the library</p>
      <p class="s">Site storage: ${formatBytes(usage)}${quota ? ` of ${formatBytes(quota)} (${pct}% used)` : ''}. Free for this site: ${quota ? formatBytes(free) : 'unknown'}.</p>
      <p class="${S.persisted ? 's' : 'loss'}">Persistent storage: ${S.persisted ? 'granted. The browser should keep this library.' : 'not granted. Android can delete the library when the phone is low on space.'}</p>
      ${low ? '<p class="loss">Free space for this site is low. A large import can fail, and the browser may clear the library.</p>' : ''}
      ${S.persisted ? '' : '<button class="pill" data-act="persist">Keep music on this device</button>'}
      ${S.lastReport ? '<button class="pill" data-act="import-report">Last import details</button>' : ''}
    </section>
    <section>
      <h2>Library</h2>
      <button class="pill ${S.cleanTitles ? 'solid' : ''}" data-act="toggle-clean" aria-pressed="${S.cleanTitles ? 'true' : 'false'}">Clean up titles</button>
      <p class="s">Hides “- YouTube”, “(Official Audio)”, and similar junk in song names. Original tags stay stored. Search still finds the original text.</p>
      <button class="pill danger" data-act="wipe">Remove all music</button>
    </section>
    <section>
      <h2>Keyboard</h2>
      <p class="s">Space plays or pauses. N next, P previous. Left and right seek while the player is open.</p>
    </section>
    <p id="app-version" class="version">Music ${esc(APP_VERSION)}</p>
  </div>`;
}

function paintTabs() {
  if (S.view.name === 'home' || S.view.name === 'explore' || S.view.name === 'library') S.tab = S.view.name;
  for (const name of ['home', 'explore', 'library']) {
    const button = $(`tab-${name}`);
    if (S.tab === name) button.setAttribute('aria-current', 'page');
    else button.removeAttribute('aria-current');
  }
}

function navigate(next) {
  S.stack.push(S.view);
  S.view = next;
  showView({ scroll: true });
}

function back() {
  S.view = S.stack.pop() || { name: S.tab || 'home' };
  showView({ scroll: true });
}

function tabTo(name) {
  S.stack = [];
  S.view = { name };
  S.tab = name;
  showView({ scroll: true });
}

function openSheet(html) {
  const sheet = $('sheet');
  sheet.hidden = false;
  sheet.innerHTML = `<div class="backdrop" data-act="close-sheet"></div><div class="sheet" role="dialog" aria-modal="true">${html}</div>`;
}

function closeSheet() {
  const sheet = $('sheet');
  sheet.hidden = true;
  sheet.innerHTML = '';
}

function openAddSheet() {
  openSheet(`<h3 class="sheet-title">Add music</h3>
    <button class="rowbtn" data-act="add-files">${ic('i-add')} Audio files</button>
    <button class="rowbtn" data-act="add-folder">${ic('i-folder')} Folder</button>
    <p class="sheet-note">The audio is copied into this app, including nested folders when the phone shares them, and stays after you close it. You can also drop a folder onto the page.</p>`);
}

function openSongMenu(id) {
  const song = index.byId.get(id);
  if (!song) return;
  const liked = isLiked(id);
  const onPlaylist = S.view.name === 'playlist';
  const remove = onPlaylist
    ? `<button class="rowbtn" data-act="remove-from-pl" data-id="${song.id}">${ic('i-close')} Remove from playlist</button>`
    : '';
  const view = shown(song);
  openSheet(`<div class="sheet-song">${artHtml(song.artKey, view.album || view.title, 'sheet-art')}<div><div class="t">${esc(view.title)}</div><div class="s">${esc(view.artist)}</div></div></div>
    <button class="rowbtn" data-act="menu-next" data-id="${song.id}">${ic('i-next')} Play next</button>
    <button class="rowbtn" data-act="menu-queue" data-id="${song.id}">${ic('i-list')} Add to queue</button>
    <button class="rowbtn" data-act="add-to-pl" data-id="${song.id}">${ic('i-add')} Add to playlist</button>
    <button class="rowbtn" data-act="like" data-id="${song.id}">${ic('i-thumb')} ${liked ? 'Unlike' : 'Like'}</button>
    <button class="rowbtn" data-act="goto-album" data-id="${song.id}">${ic('i-library')} Go to album</button>
    <button class="rowbtn" data-act="goto-artist" data-id="${song.id}">${ic('i-explore')} Go to artist</button>
    ${remove}
    <button class="rowbtn danger" data-act="ask-delete" data-id="${song.id}">${ic('i-delete')} Delete from library</button>`);
}

function openAddToPlaylist(songId) {
  const rows = playlists.map((pl) => {
    const on = pl.songIds.includes(songId);
    return `<button class="rowbtn${on ? ' checked' : ''}" data-act="pl-toggle" data-pl="${pl.id}" data-id="${songId}" data-pl-toggle="${pl.id}">
      ${ic(pl.system ? 'i-thumb' : 'i-list')}<span>${esc(pl.name)}</span><span class="checkline">${on ? ic('i-check') : ''}</span></button>`;
  }).join('');
  openSheet(`<h3 class="sheet-title">Add to playlist</h3>
    <form data-act="create-pl" data-id="${songId}">
      <input name="name" type="text" maxlength="80" placeholder="New playlist name" aria-label="New playlist name" required>
      <div class="sheet-actions"><button class="pill solid sm" type="submit">Create</button></div>
    </form>
    ${rows}`);
}

function openCreatePlaylist() {
  openSheet(`<h3 class="sheet-title">New playlist</h3>
    <form data-act="create-pl">
      <input name="name" type="text" maxlength="80" placeholder="Playlist name" aria-label="Playlist name" required>
      <div class="sheet-actions"><button class="pill" type="button" data-act="close-sheet">Cancel</button><button class="pill solid sm" type="submit">Create</button></div>
    </form>`);
  $('sheet').querySelector('input')?.focus();
}

function openPlaylistMenu(id) {
  const pl = playlists.find((p) => p.id === id);
  if (!pl || pl.system) return;
  openSheet(`<h3 class="sheet-title">${esc(pl.name)}</h3>
    <button class="rowbtn" data-act="ask-rename" data-pl="${pl.id}">${ic('i-list')} Rename</button>
    <button class="rowbtn danger" data-act="ask-delete-pl" data-pl="${pl.id}">${ic('i-delete')} Delete playlist</button>`);
}

function markPlaying() {
  const id = player?.currentId || '';
  document.querySelectorAll('.song.on').forEach((el) => {
    if (el.dataset.song !== id) el.classList.remove('on');
  });
  if (!id) return;
  document.querySelectorAll(`.song[data-song="${CSS.escape(id)}"]`).forEach((el) => el.classList.add('on'));
}

function paintPlayIcons() {
  const playing = !!player?.playing;
  const miniPlay = $('mini-play');
  const npPlay = $('np-play');
  miniPlay.innerHTML = ic(playing ? 'i-pause' : 'i-play');
  miniPlay.setAttribute('aria-label', playing ? 'Pause' : 'Play');
  npPlay.innerHTML = ic(playing ? 'i-pause' : 'i-play', 'ic xl');
  npPlay.setAttribute('aria-label', playing ? 'Pause' : 'Play');
  const shuf = $('np-shuf');
  shuf.setAttribute('aria-pressed', player.shuffle ? 'true' : 'false');
  const rep = $('np-rep');
  rep.setAttribute('aria-pressed', player.repeat === 'off' ? 'false' : 'true');
  rep.classList.toggle('one', player.repeat === 'one');
  rep.setAttribute('aria-label', player.repeat === 'one' ? 'Repeat one' : player.repeat === 'all' ? 'Repeat all' : 'Repeat off');
  const vol = $('np-vol');
  if (document.activeElement !== vol) vol.value = String(Math.round(mediaEl().volume * 100));
}

function paintLikeButtons() {
  const on = !!(player?.currentId && isLiked(player.currentId));
  for (const id of ['mini-like', 'np-like']) {
    const button = $(id);
    button.classList.toggle('on', on);
    button.setAttribute('aria-pressed', on ? 'true' : 'false');
    button.setAttribute('aria-label', on ? 'Unlike' : 'Like');
  }
}

async function paintBoxArt(boxId, imgId, song) {
  const box = $(boxId);
  const img = $(imgId);
  box.style.setProperty('--h', String(hue(song.album || song.title)));
  if (!song.artKey) {
    img.removeAttribute('src');
    delete img.dataset.key;
    box.classList.remove('has-art');
    return null;
  }
  if (img.dataset.key === song.artKey && img.getAttribute('src')) {
    box.classList.add('has-art');
    return img.src;
  }
  const url = await artURL(song.artKey);
  if (player.currentId !== song.id) return url;
  img.dataset.key = song.artKey;
  if (url) img.src = url;
  else img.removeAttribute('src');
  box.classList.toggle('has-art', !!url);
  return url;
}

async function applyGlow(artKey, url) {
  const np = $('np');
  if (!artKey || !url) { np.style.setProperty('--glow', '#3a3a3a'); return; }
  if (glowCache.has(artKey)) { np.style.setProperty('--glow', glowCache.get(artKey)); return; }
  try {
    const img = new Image();
    img.src = url;
    await img.decode();
    const canvas = document.createElement('canvas');
    canvas.width = 12;
    canvas.height = 12;
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    ctx.drawImage(img, 0, 0, 12, 12);
    const data = ctx.getImageData(0, 0, 12, 12).data;
    let r = 0; let g = 0; let b = 0; let n = 0;
    for (let i = 0; i < data.length; i += 4) {
      if (data[i] + data[i + 1] + data[i + 2] < 24) continue;
      r += data[i]; g += data[i + 1]; b += data[i + 2]; n += 1;
    }
    if (!n) n = 1;
    const color = `rgb(${Math.min(255, Math.round((r / n) * 1.2))}, ${Math.min(255, Math.round((g / n) * 1.2))}, ${Math.min(255, Math.round((b / n) * 1.2))})`;
    glowCache.set(artKey, color);
    if (pinnedKey === artKey) np.style.setProperty('--glow', color);
  } catch {
    np.style.setProperty('--glow', '#3a3a3a');
  }
}

function paintMini() {
  const mini = $('mini');
  const song = player.currentId ? index.byId.get(player.currentId) : null;
  if (!song) {
    mini.hidden = true;
    document.body.classList.remove('has-player');
    document.title = 'Music';
    return;
  }
  mini.hidden = false;
  document.body.classList.add('has-player');
  const view = shown(song);
  $('mini-title').textContent = view.title;
  $('mini-artist').textContent = view.artist;
  document.title = `${view.title} · ${view.artist}`;
  paintLikeButtons();
  paintPlayIcons();
  paintBoxArt('mini-artbox', 'mini-img', song);
}

function paintProgress() {
  const d = mediaEl().duration;
  const t = mediaEl().currentTime || 0;
  const ratio = Number.isFinite(d) && d > 0 ? Math.min(1, Math.max(0, t / d)) : 0;
  $('mini-bar').style.transform = `scaleX(${ratio})`;
  const seek = $('np-seek');
  if (seek.dataset.drag !== '1') {
    const v = Math.round(ratio * 1000);
    seek.value = String(v);
    seek.style.setProperty('--pct', `${(ratio * 100).toFixed(2)}%`);
    seek.setAttribute('aria-valuenow', String(v));
    seek.setAttribute('aria-valuetext', fmt(t));
  }
  $('np-cur').textContent = fmt(t);
  $('np-dur').textContent = Number.isFinite(d) ? fmt(d) : '0:00';
}

async function paintPlayer() {
  const song = player.currentId ? index.byId.get(player.currentId) : null;
  if (!song) return;
  const view = shown(song);
  pinnedKey = song.artKey || '';
  $('np-title').textContent = view.title;
  $('np-artist').textContent = view.artist;
  $('np-from').textContent = view.album || '';
  paintLikeButtons();
  paintPlayIcons();
  paintProgress();
  const url = await paintBoxArt('np-artbox', 'np-img', song);
  if (player.currentId === song.id) applyGlow(song.artKey, url);
}

function queueScroller() {
  return window.matchMedia('(min-width: 720px)').matches ? $('qscroll') : $('np-body');
}

function bindQueue() {
  if (queueVirtual) {
    queueVirtual.destroy();
    queueVirtual = null;
  }
  refreshQueue();
}

function refreshQueue() {
  if (!S.npOpen) return;
  const host = $('qhost');
  const count = Math.max(0, player.queue.length - player.index - 1);
  $('qcount').textContent = count ? String(count) : '';
  if (!count) {
    if (queueVirtual) { queueVirtual.destroy(); queueVirtual = null; }
    host.replaceChildren();
    host.style.height = 'auto';
    host.innerHTML = '<p class="qempty">Nothing else is queued.</p>';
    return;
  }
  if (!queueVirtual) {
    queueVirtual = createVirtual({
      scrollEl: queueScroller(),
      host,
      getMetrics: () => ({
        count: Math.max(0, player.queue.length - player.index - 1),
        cols: 1,
        rowHeight: 64,
        stamp: `${player.index}:${player.queue.length}:${player.currentId}`,
        onPaint: hydrate,
      }),
      renderItem: (i) => {
        const qi = player.index + 1 + i;
        const song = index.byId.get(player.queue[qi]);
        if (!song) return '';
        const view = shown(song);
        return `<div class="song qsong"><button class="song-main" data-act="q-jump" data-q="${qi}">
            ${artHtml(song.artKey, view.title, 'thumb')}
            <span class="meta"><span class="t">${esc(view.title)}</span><span class="s">${esc(view.artist)}</span></span>
          </button><button class="icon-btn" data-act="q-remove" data-q="${qi}" aria-label="Remove from queue">${ic('i-close')}</button></div>`;
      },
    });
    return;
  }
  queueVirtual.paint();
}

function openPlayer() {
  if (!player.currentId) return;
  const np = $('np');
  np.classList.add('open');
  np.setAttribute('aria-hidden', 'false');
  np.removeAttribute('inert');
  S.npOpen = true;
  paintPlayer();
  bindQueue();
}

function closePlayer() {
  const np = $('np');
  np.classList.remove('open');
  np.setAttribute('aria-hidden', 'true');
  np.setAttribute('inert', '');
  S.npOpen = false;
}

let saveTimer = 0;
let lastTimeSave = 0;
function maybeSave(force) {
  const now = Date.now();
  if (!force && now - lastTimeSave < 5000) return;
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => {
    lastTimeSave = Date.now();
    db.setKV('player', player.snapshot()).catch(() => {});
  }, force ? 40 : 180);
}

function onPlayer(kind) {
  if (kind === 'time') {
    paintProgress();
    maybeSave(false);
    return;
  }
  paintMini();
  markPlaying();
  if (S.npOpen) {
    if (kind === 'track') paintPlayer();
    else paintPlayIcons();
    if (kind === 'track' || kind === 'queue') refreshQueue();
  }
  if (kind !== 'time') maybeSave(true);
}

function playSongFrom(id, ctx) {
  let ids;
  if (ctx === 'recent') ids = index.recent.map((s) => s.id);
  else if (ctx === 'picks') ids = quickPicks().map((s) => s.id);
  else ids = contextIds();
  if (!ids.includes(id)) ids = [id, ...ids];
  player.playIds(ids, id);
}

function playContext(mode) {
  const ids = contextIds();
  if (!ids.length) return;
  const shuffle = mode === 'shuffle';
  const start = shuffle ? ids[Math.floor(Math.random() * ids.length)] : ids[0];
  player.playIds(ids, start, { shuffle });
}

async function toggleLike(id) {
  const pl = playlists.find((p) => p.id === 'liked');
  if (!pl || !index.byId.has(id)) return;
  const at = pl.songIds.indexOf(id);
  if (at >= 0) pl.songIds.splice(at, 1);
  else pl.songIds.unshift(id);
  pl.updatedAt = Date.now();
  await db.putPlaylist(pl);
  paintLikeButtons();
  if (S.view.name === 'playlist' && S.view.id === 'liked') showView({ scroll: false });
  if (S.view.name === 'explore' && !S.query) renderBody();
  toast(at >= 0 ? 'Removed from Liked songs' : 'Saved to Liked songs');
}

async function togglePlaylist(plId, songId) {
  const pl = playlists.find((p) => p.id === plId);
  if (!pl || !index.byId.has(songId)) return;
  const at = pl.songIds.indexOf(songId);
  if (at >= 0) pl.songIds.splice(at, 1);
  else pl.songIds.push(songId);
  pl.updatedAt = Date.now();
  await db.putPlaylist(pl);
  const on = pl.songIds.includes(songId);
  const button = document.querySelector(`[data-pl-toggle="${CSS.escape(plId)}"]`);
  if (button) {
    button.classList.toggle('checked', on);
    const mark = button.querySelector('.checkline');
    if (mark) mark.innerHTML = on ? ic('i-check') : '';
  }
  if (S.view.name === 'playlist' && S.view.id === plId) showView({ scroll: false });
}

async function createPlaylist(name, songId) {
  const title = name.trim().slice(0, 80);
  if (!title) return;
  const pl = {
    id: crypto.randomUUID(),
    name: title,
    system: false,
    songIds: songId && index.byId.has(songId) ? [songId] : [],
    createdAt: Date.now(),
    updatedAt: Date.now(),
  };
  playlists.push(pl);
  await db.putPlaylist(pl);
  toast(`Created “${title}”`);
  if (songId) openAddToPlaylist(songId);
  else {
    closeSheet();
    if (S.view.name === 'library' && S.chip === 'playlists') showView({ scroll: false });
    navigate({ name: 'playlist', id: pl.id });
  }
}

async function renamePlaylist(id, name) {
  const pl = playlists.find((p) => p.id === id);
  const title = name.trim().slice(0, 80);
  if (!pl || pl.system || !title) return;
  pl.name = title;
  pl.updatedAt = Date.now();
  await db.putPlaylist(pl);
  closeSheet();
  showView({ scroll: false });
  toast('Playlist renamed');
}

async function deletePlaylist(id) {
  const pl = playlists.find((p) => p.id === id);
  if (!pl || pl.system) return;
  playlists = playlists.filter((p) => p.id !== id);
  await db.deletePlaylist(id);
  closeSheet();
  if (S.view.name === 'playlist' && S.view.id === id) back();
  else showView({ scroll: false });
  toast('Playlist deleted');
}

async function removeFromCurrentPlaylist(songId) {
  if (S.view.name !== 'playlist') return;
  if (S.view.id === 'liked') { await toggleLike(songId); closeSheet(); return; }
  await togglePlaylist(S.view.id, songId);
  closeSheet();
  toast('Removed from playlist');
}

async function deleteSong(id) {
  const song = index.byId.get(id);
  if (!song) return;
  await player.removeSong(id);
  await db.deleteAudio(id);
  await opfs.deleteTrack(id);
  await db.deleteSong(id);
  for (const pl of playlists) {
    const at = pl.songIds.indexOf(id);
    if (at >= 0) {
      pl.songIds.splice(at, 1);
      pl.updatedAt = Date.now();
      await db.putPlaylist(pl);
    }
  }
  if (song.artKey && !songs.some((s) => s.id !== id && s.artKey === song.artKey)) {
    await db.deleteArt(song.artKey);
    const url = artUrls.get(song.artKey);
    if (url) { URL.revokeObjectURL(url); artUrls.delete(song.artKey); }
    glowCache.delete(song.artKey);
  }
  songs = songs.filter((s) => s.id !== id);
  reindex();
  picksStamp = -1;
  closeSheet();
  showView({ scroll: false });
  paintMini();
  if (S.npOpen) {
    if (player.currentId) { paintPlayer(); refreshQueue(); }
    else closePlayer();
  }
  toast('Removed from library');
  refreshStorage();
  stampLibrary().catch(() => {});
}

async function wipeLibrary() {
  player.clear();
  closePlayer();
  await db.clearLibrary();
  await opfs.wipeTracks();
  for (const url of artUrls.values()) URL.revokeObjectURL(url);
  artUrls.clear();
  glowCache.clear();
  songs = [];
  playlists = [];
  picksCache = null;
  picksStamp = -1;
  await ensureLiked();
  reindex();
  closeSheet();
  S.stack = [];
  S.view = { name: 'library' };
  showView({ scroll: true });
  paintMini();
  await refreshStorage();
  await stampLibrary();
  toast('Library cleared');
}

function mimeFor(file) {
  return decideAudio(file).mime || 'application/octet-stream';
}

async function hashArt(bytes) {
  const data = bytes.byteOffset === 0 && bytes.byteLength === bytes.buffer.byteLength ? bytes : bytes.slice();
  if (crypto.subtle) {
    const digest = await crypto.subtle.digest('SHA-256', data);
    return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('');
  }
  let h = 2166136261;
  for (let i = 0; i < data.length; i++) { h ^= data[i]; h = Math.imul(h, 16777619); }
  return (h >>> 0).toString(16);
}

function showImport() {
  const overlay = $('overlay');
  overlay.hidden = false;
  const title = $('imp-title');
  if (title) title.textContent = 'Copying music';
  paintImport(0, 0, 'Starting…', 0, 0);
}

function paintImport(done, total, name, added, failed) {
  const bar = $('imp-bar');
  const label = $('imp-count');
  const file = $('imp-name');
  const addedEl = $('imp-added');
  const leftEl = $('imp-left');
  const failedEl = $('imp-failed');
  const remaining = Math.max(0, (total || 0) - (done || 0));
  const pct = total ? Math.min(100, Math.round((done / total) * 100)) : 0;
  if (bar) bar.style.width = `${pct}%`;
  if (label) label.textContent = total ? `${done} of ${total}` : (name || '');
  if (file) file.textContent = name || '';
  if (addedEl) addedEl.textContent = String(added);
  if (leftEl) leftEl.textContent = String(total ? remaining : 0);
  if (failedEl) failedEl.textContent = String(failed);
}

function paintLive(info) {
  const el = $('imp-live');
  if (!el) return;
  if (!info) { el.textContent = ''; return; }
  const received = info.bytes > 0 ? `${formatBytes(info.bytes)} received` : 'Waiting for the phone to send this file';
  const stallLeft = Math.ceil(((info.stallMs || 0) - (info.waitingMs || 0)) / 1000);
  const hardLeft = Math.ceil((info.hardLeft || 0) / 1000);
  const left = Math.max(0, Math.min(stallLeft, hardLeft));
  if ((info.waitingMs || 0) > 1200) el.textContent = `${received}. Currently stuck, skipping in ${left}s`;
  else el.textContent = received;
}

function hideImport() {
  paintLive(null);
  $('overlay').hidden = true;
}

function paintFrame() {
  return new Promise((resolve) => {
    requestAnimationFrame(() => setTimeout(resolve, 0));
  });
}

let wakeLock = null;
async function acquireWakeLock() {
  try {
    if (!navigator.wakeLock?.request) return;
    wakeLock = await navigator.wakeLock.request('screen');
    wakeLock.addEventListener?.('release', () => { wakeLock = null; });
  } catch {
    wakeLock = null;
  }
}

async function releaseWakeLock() {
  try { await wakeLock?.release(); } catch { /* already released */ }
  wakeLock = null;
}

function postServiceWorker(message) {
  const sw = navigator.serviceWorker;
  if (!sw) return;
  sw.controller?.postMessage(message);
  sw.getRegistration?.().then((reg) => {
    reg?.waiting?.postMessage(message);
    reg?.installing?.postMessage(message);
  }).catch(() => {});
}

function setImportingFlag(active) {
  postServiceWorker({ type: 'importing', value: active });
}

async function rememberImport(session) {
  try { await db.setKV('importSession', session); } catch { /* the songs themselves are the resume record */ }
}

async function stampLibrary() {
  const est = await db.storageEstimate();
  const persisted = await db.isPersisted();
  S.storage = est;
  S.persisted = persisted;
  const stamp = { count: songs.length, persisted, usage: est.usage || 0, quota: est.quota || 0, at: Date.now() };
  try { await db.setKV('libraryStamp', stamp); } catch { /* ignore */ }
  try { await opfs.writeStamp(stamp); } catch { /* ignore */ }
  try { await opfs.writeCatalog({ songs, playlists, at: stamp.at }); } catch { /* ignore */ }
}

function storageSentence(est) {
  const usage = est?.usage || 0;
  const quota = est?.quota || 0;
  const free = quota > usage ? quota - usage : 0;
  if (!quota) return `This site is using ${formatBytes(usage)}. The browser did not say how much space is left.`;
  return `This site is using ${formatBytes(usage)} of ${formatBytes(quota)}. About ${formatBytes(free)} is free for this site.`;
}

function openImportReport(report) {
  S.lastReport = report;
  const groups = new Map();
  for (const item of report.problems || []) {
    const key = item.summary || item.reason || 'Couldn’t copy this file into the app.';
    let group = groups.get(key);
    if (!group) {
      group = { summary: key, count: 0, name: item.name || '', message: item.message || '' };
      groups.set(key, group);
    }
    group.count += 1;
    if (!group.name && item.name) group.name = item.name;
    if (!group.message && item.message) group.message = item.message;
  }
  const groupHtml = [...groups.values()].map((group) => `<div class="report-group">
      <p><b>${group.count}</b> ${esc(group.summary)}</p>
      ${group.name || group.message ? `<p class="why">${esc([group.name, group.message].filter(Boolean).join(': '))}</p>` : ''}
    </div>`).join('');
  const listed = (report.problems || []).slice(0, 40);
  const extra = (report.problems || []).length - listed.length;
  const rows = listed.map((item) => `<div class="report-row"><div class="path">${esc(item.path)}</div><div class="why">${esc(item.summary || item.reason)}${item.name ? ` (${esc(item.name)})` : ''}</div></div>`).join('');
  const folderLine = report.directory
    ? (report.nested
      ? `Looked through ${report.folderCount} folder${report.folderCount === 1 ? '' : 's'}, including nested ones.`
      : 'This pick didn’t include any subfolders. Android’s folder picker sometimes shares only the top folder. Music walks every nested folder the browser actually hands over — pick the parent folder again, or pick each genre folder.')
    : '';
  const retryLabel = report.quotaHit ? 'Continue after freeing space' : 'Retry failed files';
  const retryBtn = (report.retryCount || 0) > 0
    ? `<button class="pill" data-act="retry-failed">${retryLabel}</button>`
    : '';
  openSheet(`<h3 class="sheet-title">Import</h3>
    <div class="report-summary">
      <p>Added ${report.added} song${report.added === 1 ? '' : 's'}.</p>
      ${report.problems.length ? `<p>${report.problems.length} file${report.problems.length === 1 ? '' : 's'} couldn’t be added.</p>` : ''}
      ${report.skipped ? `<p>${report.skipped} already in the library.</p>` : ''}
      ${folderLine ? `<p>${esc(folderLine)}</p>` : ''}
      ${report.canceled ? '<p>Import was canceled before the end. Choose the same folder to continue. Songs already copied are skipped.</p>' : ''}
      ${report.quotaHit ? `<p class="loss">Phone storage is full, so the import stopped. Songs already copied are kept. ${esc(storageSentence(report.storage || S.storage))}</p>` : ''}
      ${report.stallMessage ? `<p class="loss">${esc(report.stallMessage)}</p>` : ''}
      ${!report.quotaHit && report.storage && report.problems.length ? `<p>${esc(storageSentence(report.storage))} This is the space reading from when the first copy failed.</p>` : ''}
      ${groupHtml}
    </div>
    ${rows ? `<div class="report-list" id="import-report">${rows}${extra > 0 ? `<div class="report-row"><div class="why">And ${extra} more.</div></div>` : ''}</div>` : ''}
    <div class="sheet-actions">${retryBtn}<button class="pill solid sm" data-act="close-sheet">Done</button></div>`);
}

async function importFiles(fileList, { directory = false } = {}) {
  const files = [...fileList];
  if (!files.length) { toast('No files found'); return null; }
  if (importing) { toast('Still adding music'); return null; }
  importing = true;
  setImportingFlag(true);
  S.cancelImport = false;
  const stats = folderStats(files);
  showImport();
  await acquireWakeLock();
  let added = 0;
  let skipped = 0;
  const problems = [];
  const retryFiles = [];
  let quotaHit = false;
  let stallStop = false;
  let stallMessage = '';
  let stallStreak = 0;
  let done = 0;
  let storageAtFailure = null;
  const rememberStorage = async () => {
    if (storageAtFailure) return storageAtFailure;
    try { storageAtFailure = await db.storageEstimate(); } catch { storageAtFailure = S.storage; }
    if (storageAtFailure) S.storage = storageAtFailure;
    return storageAtFailure;
  };
  const saveAudio = async (id, file, mime, note, gate) => {
    let last;
    for (let attempt = 0; attempt < 3; attempt++) {
      if (gate?.aborted || S.cancelImport) throw Object.assign(new Error('Import canceled'), { name: 'ImportCanceled' });
      try {
        if (attempt) await new Promise((resolve) => setTimeout(resolve, 300 * (2 ** (attempt - 1))));
        if (await opfs.opfsAvailable()) {
          const size = await opfs.writeTrack(id, file, note, gate);
          return { size, storage: 'opfs' };
        }
        const copied = new Blob([await file.arrayBuffer()], { type: mime });
        if (note) note(copied.size);
        return { size: copied.size, storage: 'idb', blob: copied };
      } catch (err) {
        last = err;
        await Promise.race([
          opfs.deleteTrack(id).catch(() => {}),
          new Promise((resolve) => setTimeout(resolve, 800)),
        ]);
        if (gate?.aborted || err?.name === 'StallError' || err?.name === 'ImportCanceled' || !isTransientIOError(err) || attempt === 2) throw err;
      }
    }
    throw last;
  };
  const copyWatched = (file, id, mime) => {
    const gate = { aborted: false, reader: null, writable: null };
    return watchJob({
      stallMs: stallLimitMs(),
      hardMs: hardTimeoutMs(file.size),
      shouldStop: () => S.cancelImport,
      onProgress: paintLive,
      abort() {
        gate.aborted = true;
        try { gate.reader && gate.reader.cancel(); } catch { /* ignore */ }
        try { gate.writable && gate.writable.abort(); } catch { /* ignore */ }
      },
      run: async (progress) => {
        const ext = (file.name || '').split('.').pop().toLowerCase();
        if (ext === 'm4a' || ext === 'm4b' || ext === 'm4p' || ext === 'mp4') {
          const head = new Uint8Array(await file.slice(0, Math.min(file.size || 0, 64 * 1024)).arrayBuffer());
          if (looksDRMProtected(head, ext)) throw Object.assign(new Error('DRM'), { name: 'DRMError' });
        }
        if (gate.aborted || S.cancelImport) throw Object.assign(new Error('Import canceled'), { name: 'ImportCanceled' });
        const meta = await readMetadata(file);
        if (gate.aborted || S.cancelImport) throw Object.assign(new Error('Import canceled'), { name: 'ImportCanceled' });
        const saved = await saveAudio(id, file, mime, progress, gate);
        return { meta, saved };
      },
    });
  };
  try {
    await rememberImport({ active: true, total: files.length, done: 0, added: 0, failed: 0, at: Date.now() });
    for (let i = 0; i < files.length; i++) {
      if (S.cancelImport) break;
      const file = files[i];
      const path = relativePath(file);
      const name = file.name || path.split('/').pop() || 'audio';
      done = i;
      paintImport(i, files.length, path, added, problems.length);
      await paintFrame();
      if (window.__IMPORT_PAUSE_MS) await new Promise((resolve) => setTimeout(resolve, window.__IMPORT_PAUSE_MS));
      const earlyKey = fileResumeKey(file, file.size || 0);
      if ((file.size || 0) > 0 && fileKeys.has(earlyKey)) {
        skipped += 1;
        continue;
      }
      const decision = decideAudio(file);
      if (!decision.accept) {
        problems.push({ path, reason: decision.reason, summary: decision.reason });
        continue;
      }
      try {
        const est = await db.storageEstimate();
        S.storage = est;
        const free = (est.quota || 0) > (est.usage || 0) ? est.quota - est.usage : 0;
        if (est.quota && ((file.size || 0) > free || est.usage + (file.size || 0) > est.quota * 0.9)) {
          quotaHit = true;
          storageAtFailure = est;
          retryFiles.push(...files.slice(i));
          break;
        }
        const identity = fileResumeKey(file, file.size || 0);
        if (file.size && fileKeys.has(identity)) {
          skipped += 1;
          continue;
        }
        paintLive({ bytes: 0, waitingMs: 0, hardLeft: hardTimeoutMs(file.size), stallMs: stallLimitMs() });
        const id = crypto.randomUUID();
        const copied = await copyWatched(file, id, decision.mime);
        const meta = copied.meta;
        const saved = copied.saved;
        if (!saved.size) throw Object.assign(new Error('empty copy'), { name: 'EmptyFileError' });
        let artKey = '';
        if (meta.art?.data?.length) {
          try {
            const artBytes = meta.art.data.slice();
            artKey = await hashArt(artBytes);
            if (!artKeySet.has(artKey)) {
              await db.putArt({ key: artKey, blob: new Blob([artBytes], { type: meta.art.mime || 'image/jpeg' }), mime: meta.art.mime || 'image/jpeg' });
              artKeySet.add(artKey);
            }
          } catch (err) {
            console.warn('album art skipped', name, err);
            artKey = '';
          }
        }
        const song = {
          id,
          title: String(meta.title || name).slice(0, 300),
          artist: String(meta.artist || 'Unknown artist').slice(0, 300),
          album: String(meta.album || folderOf(file) || 'Unknown album').slice(0, 300),
          albumArtist: String(meta.albumArtist || '').slice(0, 300),
          track: meta.track || 0,
          disc: meta.disc || 0,
          year: meta.year || '',
          filename: name,
          path,
          fileKey: identity,
          mime: decision.mime,
          storage: saved.storage,
          size: saved.size,
          addedAt: Date.now(),
          artKey,
          duration: 0,
        };
        try {
          if (saved.storage === 'idb') await db.putSongAndAudio(song, saved.blob);
          else await db.putSong(song);
        } catch (err) {
          if (saved.storage === 'opfs') await opfs.deleteTrack(id);
          throw err;
        }
        songs.push(song);
        fileKeys.add(identity);
        if (file.size && file.size !== saved.size) fileKeys.add(fileResumeKey(file, saved.size));
        added += 1;
        stallStreak = 0;
        paintLive(null);
      } catch (err) {
        console.error(path, err);
        paintLive(null);
        if (err?.name === 'DRMError') {
          problems.push({ path, reason: 'This file is DRM-protected, so Chrome can’t play it.', summary: 'This file is DRM-protected, so Chrome can’t play it.' });
          stallStreak = 0;
        } else if (err?.name === 'ImportCanceled' || S.cancelImport) {
          retryFiles.push(...files.slice(i));
          break;
        } else {
          await rememberStorage();
          if (isStorageFull(err)) {
            quotaHit = true;
            const explained = explainIOError(err);
            problems.push({ path, reason: explained.summary, ...explained });
            retryFiles.push(...files.slice(i));
            break;
          }
          const explained = explainIOError(err);
          problems.push({ path, reason: explained.summary, ...explained });
          if (err?.name === 'StallError') {
            stallStreak += 1;
            if (stallStreak >= 5) {
              stallStop = true;
              const folder = folderOf(file) || 'this folder';
              stallMessage = `Files in “${folder}” aren’t fully on your phone. Open the Files app, tap the folder, and keep it available offline, or choose a folder that is stored on the phone.`;
              retryFiles.push(...files.slice(i));
              break;
            }
            retryFiles.push(file);
          } else {
            stallStreak = 0;
            retryFiles.push(file);
          }
        }
      }
      if ((i + 1) % 8 === 0) {
        rememberImport({ active: true, total: files.length, done: i + 1, added, failed: problems.length, at: Date.now() });
      }
    }
    done = S.cancelImport || quotaHit || stallStop ? done : files.length;
  } finally {
    hideImport();
    await releaseWakeLock();
    importing = false;
    setImportingFlag(false);
    postServiceWorker('SKIP_WAITING');
  }
  reindex();
  picksStamp = -1;
  const interrupted = S.cancelImport || quotaHit || stallStop || done < files.length;
  S.importNote = interrupted ? { done, total: files.length } : null;
  S.retryFiles = retryFiles;
  await rememberImport({
    active: !!interrupted,
    total: files.length,
    done,
    added,
    failed: problems.length,
    at: Date.now(),
  });
  await stampLibrary();
  showView({ scroll: false });
  await refreshStorage();
  const report = {
    added,
    skipped,
    problems,
    canceled: S.cancelImport,
    quotaHit,
    stallMessage,
    directory,
    nested: stats.nestedFiles > 0,
    folderCount: stats.folderCount,
    interrupted,
    retryCount: retryFiles.length,
    storage: storageAtFailure || S.storage,
  };
  const bits = [`Added ${added} song${added === 1 ? '' : 's'}`];
  if (skipped) bits.push(`${skipped} already in the library`);
  if (problems.length) bits.push(`${problems.length} couldn’t be added`);
  if (quotaHit) bits.push('stopped because storage is full');
  if (stallStop) bits.push('stopped because files were not on the phone');
  if (S.cancelImport) bits.push('stopped — choose the folder again to continue');
  toast(bits.join(' · '));
  if (problems.length || (directory && !stats.nestedFiles) || interrupted) openImportReport(report);
  return report;
}

async function collectDropped(dt) {
  const items = [...(dt.items || [])];
  const entries = items.map((item) => (item.webkitGetAsEntry ? item.webkitGetAsEntry() : null)).filter(Boolean);
  if (!entries.length) return [...(dt.files || [])];
  const walked = await walkEntries(entries);
  return mergeFileLists(walked, [...(dt.files || [])]);
}

async function filesFromDirectoryInput(input, onFound) {
  const listed = [...(input.files || [])];
  const entries = input.webkitEntries ? [...input.webkitEntries] : [];
  let walked = [];
  if (entries.length) {
    try { walked = await walkEntries(entries, onFound); } catch (err) { console.warn('folder walk failed', err); }
  }
  input.value = '';
  return mergeFileLists(walked, listed);
}

function noteFound(count, path) {
  const name = $('imp-name');
  const label = $('imp-count');
  if (name) name.textContent = path || '';
  if (label) label.textContent = `Found ${count} files`;
}

async function migrateIdbAudio() {
  if (!await opfs.opfsAvailable()) return;
  for (const song of songs.slice()) {
    if (importing) return;
    if (song.storage === 'opfs') continue;
    let blob = null;
    try { blob = await db.getAudio(song.id); } catch { continue; }
    if (!blob || !blob.size) continue;
    try {
      const est = await db.storageEstimate();
      if (est.quota && est.usage + blob.size > est.quota * 0.92) return;
      await opfs.writeTrack(song.id, blob);
      song.storage = 'opfs';
      await db.putSong(song);
      await db.deleteAudio(song.id);
    } catch (err) {
      console.warn('could not move audio into file storage', err);
      return;
    }
  }
}

async function restoreFromCatalog() {
  const catalog = await opfs.readCatalog();
  if (!catalog?.songs?.length) return false;
  let present = 0;
  for (const song of catalog.songs.slice(0, 3)) {
    try {
      const file = await opfs.readTrack(song.id);
      if (file?.size) present += 1;
    } catch { /* that copy is gone */ }
  }
  if (!present) return false;
  for (const song of catalog.songs) {
    try { await db.putSong(song); } catch { /* keep going */ }
  }
  for (const pl of catalog.playlists || []) {
    try { await db.putPlaylist(pl); } catch { /* keep going */ }
  }
  songs = await db.getAll('songs');
  playlists = await db.getAll('playlists');
  S.libraryRestored = songs.length;
  return songs.length > 0;
}

async function ensureLiked() {
  if (playlists.some((p) => p.id === 'liked')) return;
  const pl = { id: 'liked', name: 'Liked songs', system: true, songIds: [], createdAt: Date.now(), updatedAt: Date.now() };
  playlists.unshift(pl);
  await db.putPlaylist(pl);
}

function goAlbum(song) {
  const key = albumKeyOf(shown(song));
  if (!index.albums.has(key)) return;
  closePlayer();
  closeSheet();
  navigate({ name: 'album', key });
}

function goArtistName(name) {
  const id = index.artists.has(name) ? name : norm(name);
  if (!index.artists.has(id)) { toast('No other songs by this artist'); return; }
  closePlayer();
  closeSheet();
  navigate({ name: 'artist', id });
}

document.body.addEventListener('click', (event) => {
  const button = event.target.closest('[data-act]');
  if (!button || !player) return;
  const act = button.dataset.act;
  const id = button.dataset.id;
  if (act === 'tab') tabTo(button.dataset.tab);
  else if (act === 'add') openAddSheet();
  else if (act === 'add-files') { db.persistStorage(); closeSheet(); fileInput.click(); }
  else if (act === 'add-folder') { db.persistStorage(); closeSheet(); pickFolder(); }
  else if (act === 'import-report' && S.lastReport) openImportReport(S.lastReport);
  else if (act === 'retry-failed') {
    const pending = S.retryFiles || [];
    if (!pending.length) {
      toast('Those files are no longer available. Choose the same folder again. Songs already copied are skipped.');
      return;
    }
    closeSheet();
    importFiles(pending, { directory: true });
  } else if (act === 'toggle-clean') {
    S.cleanTitles = !S.cleanTitles;
    db.setKV('cleanTitles', S.cleanTitles).catch(() => {});
    reindex();
    showView({ scroll: false });
  } else if (act === 'close-sheet') closeSheet();
  else if (act === 'cancel-import') S.cancelImport = true;
  else if (act === 'chip' || act === 'see') {
    S.chip = button.dataset.chip;
    if (act === 'see') tabTo('library');
    else showView({ scroll: true });
  } else if (act === 'settings') navigate({ name: 'settings' });
  else if (act === 'back') back();
  else if (act === 'open-np') openPlayer();
  else if (act === 'close-np') closePlayer();
  else if (act === 'toggle') player.toggle();
  else if (act === 'next') player.next();
  else if (act === 'prev') player.prev();
  else if (act === 'shuffle') player.toggleShuffle();
  else if (act === 'repeat') player.cycleRepeat();
  else if (act === 'shuffle-all') {
    if (songs.length) player.playIds(songs.map((s) => s.id), songs[0].id, { shuffle: true });
  } else if (act === 'play-song') playSongFrom(id, button.dataset.ctx || '');
  else if (act === 'play-context') playContext(button.dataset.mode || 'order');
  else if (act === 'song-menu') openSongMenu(id);
  else if (act === 'menu-current' && player.currentId) openSongMenu(player.currentId);
  else if (act === 'menu-next') { player.playNext(id); closeSheet(); toast('Playing next'); }
  else if (act === 'menu-queue') { player.enqueue(id); closeSheet(); toast('Added to queue'); }
  else if (act === 'add-to-pl') openAddToPlaylist(id);
  else if (act === 'like') { toggleLike(id); closeSheet(); }
  else if (act === 'like-current' && player.currentId) toggleLike(player.currentId);
  else if (act === 'goto-album') goAlbum(index.byId.get(id));
  else if (act === 'goto-artist') goArtistName(shown(index.byId.get(id))?.artist || '');
  else if (act === 'np-album' && player.currentId) goAlbum(index.byId.get(player.currentId));
  else if (act === 'np-artist' && player.currentId) goArtistName(shown(index.byId.get(player.currentId))?.artist || '');
  else if (act === 'open-album') navigate({ name: 'album', key: decodeURIComponent(button.dataset.key || '') });
  else if (act === 'open-artist') navigate({ name: 'artist', id: decodeURIComponent(button.dataset.artist || '') });
  else if (act === 'open-playlist') navigate({ name: 'playlist', id: button.dataset.pl });
  else if (act === 'new-playlist') openCreatePlaylist();
  else if (act === 'playlist-menu') openPlaylistMenu(button.dataset.pl);
  else if (act === 'pl-toggle') togglePlaylist(button.dataset.pl, id);
  else if (act === 'remove-from-pl') removeFromCurrentPlaylist(id);
  else if (act === 'ask-delete') {
    const song = index.byId.get(id);
    openSheet(`<h3 class="sheet-title">Delete from library?</h3><p class="sheet-note">“${esc(song?.title || 'This song')}” is removed from this app, including every playlist. The original file outside the app is left alone.</p>
      <div class="sheet-actions"><button class="pill" data-act="close-sheet">Cancel</button><button class="pill danger" data-act="confirm-delete" data-id="${id}">Delete</button></div>`);
  } else if (act === 'confirm-delete') deleteSong(id);
  else if (act === 'ask-rename') {
    const pl = playlists.find((p) => p.id === button.dataset.pl);
    if (!pl) return;
    openSheet(`<h3 class="sheet-title">Rename playlist</h3><form data-act="rename-pl" data-pl="${pl.id}">
      <input name="name" type="text" maxlength="80" value="${esc(pl.name)}" aria-label="Playlist name" required>
      <div class="sheet-actions"><button class="pill" type="button" data-act="close-sheet">Cancel</button><button class="pill solid sm" type="submit">Save</button></div></form>`);
  } else if (act === 'ask-delete-pl') {
    const pl = playlists.find((p) => p.id === button.dataset.pl);
    openSheet(`<h3 class="sheet-title">Delete playlist?</h3><p class="sheet-note">“${esc(pl?.name || '')}” goes away. The songs stay in your library.</p>
      <div class="sheet-actions"><button class="pill" data-act="close-sheet">Cancel</button><button class="pill danger" data-act="confirm-delete-pl" data-pl="${button.dataset.pl}">Delete</button></div>`);
  } else if (act === 'confirm-delete-pl') deletePlaylist(button.dataset.pl);
  else if (act === 'sort') {
    S.songSort = button.dataset.sort;
    db.setKV('sort', S.songSort).catch(() => {});
    showView({ scroll: true });
  } else if (act === 'persist') {
    db.persistStorage().then(async (ok) => {
      S.persisted = ok || await db.isPersisted();
      renderBody();
      toast(S.persisted ? 'Music will stay on this device' : 'The browser did not allow persistent storage');
    });
  } else if (act === 'wipe') {
    openSheet(`<h3 class="sheet-title">Remove all music?</h3><p class="sheet-note">This deletes every song and playlist stored in the app.</p>
      <div class="sheet-actions"><button class="pill" data-act="close-sheet">Cancel</button><button class="pill danger" data-act="confirm-wipe">Remove all</button></div>`);
  } else if (act === 'confirm-wipe') wipeLibrary();
  else if (act === 'q-jump') player.jump(Number(button.dataset.q));
  else if (act === 'q-remove') { player.removeAt(Number(button.dataset.q)); toast('Removed from queue'); }
});

document.body.addEventListener('submit', (event) => {
  const form = event.target;
  if (!(form instanceof HTMLFormElement)) return;
  event.preventDefault();
  const data = new FormData(form);
  const name = String(data.get('name') || '');
  if (form.dataset.act === 'create-pl') createPlaylist(name, form.dataset.id || '');
  else if (form.dataset.act === 'rename-pl') renamePlaylist(form.dataset.pl, name);
});

document.addEventListener('keydown', (event) => {
  const typing = event.target.closest('input, textarea');
  if (event.key === 'Escape') {
    if (!$('sheet').hidden) { closeSheet(); return; }
    if (!$('overlay').hidden) return;
    if (S.npOpen) { closePlayer(); return; }
    if (S.stack.length) back();
    return;
  }
  if (typing || !player) return;
  if (event.code === 'Space') { event.preventDefault(); player.toggle(); }
  else if (event.key === 'n' || event.key === 'N') player.next();
  else if (event.key === 'p' || event.key === 'P') player.prev();
  else if (S.npOpen && event.key === 'ArrowRight') { event.preventDefault(); player.seek((mediaEl().currentTime || 0) + 5); }
  else if (S.npOpen && event.key === 'ArrowLeft') { event.preventDefault(); player.seek((mediaEl().currentTime || 0) - 5); }
});

const seek = $('np-seek');
seek.addEventListener('pointerdown', () => { seek.dataset.drag = '1'; });
const endDrag = () => { delete seek.dataset.drag; };
seek.addEventListener('pointerup', endDrag);
seek.addEventListener('pointercancel', endDrag);
seek.addEventListener('input', () => {
  const d = mediaEl().duration || 0;
  const t = (Number(seek.value) / 1000) * d;
  seek.style.setProperty('--pct', `${Number(seek.value) / 10}%`);
  $('np-cur').textContent = fmt(t);
  if (d) player?.seek(t);
});
$('np-vol').addEventListener('input', (event) => {
  player?.setVolume(Number(event.target.value) / 100);
  maybeSave(true);
});

async function pickFolder() {
  if (typeof window.showDirectoryPicker === 'function') {
    try {
      const handle = await window.showDirectoryPicker({ mode: 'read', id: 'music-library' });
      showImport();
      paintImport(0, 0, 'Reading folders…', 0, 0);
      setImportingFlag(true);
      const files = await walkDirectoryHandle(handle, '', noteFound);
      if (files.length) await importFiles(files, { directory: true });
      else { setImportingFlag(false); hideImport(); toast('That folder is empty'); }
      return;
    } catch (err) {
      setImportingFlag(false);
      hideImport();
      if (err && err.name === 'AbortError') return;
      console.warn('directory picker failed', err);
    }
  }
  dirInput.click();
}

fileInput.addEventListener('change', () => {
  const files = [...fileInput.files];
  fileInput.value = '';
  if (files.length) importFiles(files, { directory: false });
});
dirInput.addEventListener('change', async () => {
  showImport();
  paintImport(0, 0, 'Reading folders…', 0, 0);
  setImportingFlag(true);
  try {
    const files = await filesFromDirectoryInput(dirInput, noteFound);
    if (files.length) await importFiles(files, { directory: true });
    else { setImportingFlag(false); hideImport(); toast('That folder has no files'); }
  } catch (err) {
    console.error(err);
    setImportingFlag(false);
    hideImport();
    toast('Couldn’t read that folder');
  }
});

let dragDepth = 0;
document.addEventListener('dragenter', (event) => {
  if (![...(event.dataTransfer?.types || [])].includes('Files')) return;
  event.preventDefault();
  dragDepth += 1;
  $('drop').hidden = false;
});
document.addEventListener('dragover', (event) => {
  if (![...(event.dataTransfer?.types || [])].includes('Files')) return;
  event.preventDefault();
  event.dataTransfer.dropEffect = 'copy';
});
document.addEventListener('dragleave', () => {
  dragDepth -= 1;
  if (dragDepth <= 0) { dragDepth = 0; $('drop').hidden = true; }
});
document.addEventListener('drop', async (event) => {
  if (![...(event.dataTransfer?.types || [])].includes('Files')) return;
  event.preventDefault();
  dragDepth = 0;
  $('drop').hidden = true;
  const files = await collectDropped(event.dataTransfer);
  if (files.length) importFiles(files);
});

document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'hidden' && player) db.setKV('player', player.snapshot()).catch(() => {});
  if (document.visibilityState === 'visible' && importing) acquireWakeLock();
  if (document.visibilityState === 'visible') syncScreen();
});

function syncScreen() {
  const vv = window.visualViewport;
  const w = Math.round(vv?.width || window.innerWidth || 0);
  const h = Math.round(vv?.height || window.innerHeight || 0);
  if (!w || !h) return;
  const root = document.documentElement;
  root.style.setProperty('--vvw', `${w}px`);
  root.style.setProperty('--vvh', `${h}px`);
  root.style.setProperty('--vv-top', `${Math.round(vv?.offsetTop || 0)}px`);
  root.style.setProperty('--vv-left', `${Math.round(vv?.offsetLeft || 0)}px`);
  const wideNow = w >= 720;
  root.classList.toggle('is-wide', wideNow);
  const layoutW = root.clientWidth;
  const meta = document.querySelector('meta[name="viewport"]');
  if (meta && (layoutW > w + 24 || Math.abs(window.innerWidth - w) > 24)) {
    const next = `width=${w}, initial-scale=1, minimum-scale=1, viewport-fit=cover, interactive-widget=resizes-content`;
    if (meta.content !== next) meta.content = next;
  }
  if (wideNow !== wide) {
    wide = wideNow;
    if (S.npOpen) bindQueue();
  }
  S.virtual?.paint();
  if (S.npOpen && queueVirtual) queueVirtual.paint();
}

let resizeTimer = 0;
function onViewportChange() {
  syncScreen();
  clearTimeout(resizeTimer);
  resizeTimer = setTimeout(syncScreen, 60);
}
window.addEventListener('resize', onViewportChange);
window.visualViewport?.addEventListener('resize', onViewportChange);
window.visualViewport?.addEventListener('scroll', onViewportChange);
screen.orientation?.addEventListener?.('change', () => setTimeout(syncScreen, 80));

async function init() {
  try {
    await db.openDb();
    songs = await db.getAll('songs');
    playlists = await db.getAll('playlists');
    if (songs.length === 0) {
      try { await restoreFromCatalog(); } catch (err) { console.warn('catalog restore failed', err); }
    }
    await ensureLiked();
    reindex();
  } catch (err) {
    console.error(err);
    $('boot').hidden = true;
    const reason = `The music database could not be opened (${err?.name || 'Error'}: ${err?.message || 'unknown'}). The app did not delete anything.`;
    view.innerHTML = `<div class="empty"><h2>Library couldn’t be opened</h2><p class="loss">${esc(reason)}</p></div>`;
    return;
  }
  const savedImport = await db.getKV('importSession');
  const idbStamp = await db.getKV('libraryStamp');
  const fileStamp = await opfs.readStamp();
  const remembered = Math.max(idbStamp?.count || 0, fileStamp?.count || 0);
  if (songs.length === 0 && remembered > 0) {
    const kept = idbStamp?.persisted || fileStamp?.persisted;
    S.libraryLoss = kept
      ? `This app had ${remembered} songs saved, and that list is empty now. The database opened, but the songs are gone. Music did not delete them.`
      : `This app had ${remembered} songs saved, and the browser cleared them. Persistent storage was not granted, so Android can delete the library when the phone is low on space.`;
  }
  if (savedImport?.active) S.importNote = { done: savedImport.done || 0, total: savedImport.total || 0 };
  const savedClean = await db.getKV('cleanTitles');
  if (savedClean === false) S.cleanTitles = false;
  const savedSort = await db.getKV('sort');
  if (savedSort === 'artist' || savedSort === 'recent' || savedSort === 'title') S.songSort = savedSort;
  reindex();
  player = createPlayer({
    audio,
    getSong: (id) => shown(index.byId.get(id)),
    getAudio: async (id) => {
      const song = index.byId.get(id);
      if (!song || song.storage !== 'idb') {
        try { return await opfs.readTrack(id); } catch { /* older copies live in IndexedDB */ }
      }
      return db.getAudio(id);
    },
    getArt: (key) => db.getArt(key),
    onChange: onPlayer,
    onDuration: (id, dur) => {
      const song = index.byId.get(id);
      if (!song || !Number.isFinite(dur) || dur <= 0) return;
      if (song.duration && Math.abs(song.duration - dur) < 0.4) return;
      song.duration = dur;
      db.putSong(song).catch(() => {});
    },
    onError: (id) => {
      const song = index.byId.get(id);
      toast(song
        ? `Can’t play “${song.title}”. The copy in the app is missing, or Chrome can’t play this format.`
        : 'Can’t play that file.');
    },
  });
  const saved = await db.getKV('player');
  player.restore(saved, (id) => index.byId.has(id));
  S.storage = await db.storageEstimate();
  S.persisted = await db.isPersisted();
  db.persistStorage().then(async (ok) => { S.persisted = ok || await db.isPersisted(); });
  showView({ scroll: true });
  paintMini();
  syncScreen();
  $('boot').hidden = true;
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('./sw.js', { scope: './', updateViaCache: 'none' })
      .then(() => { if (!importing) postServiceWorker('SKIP_WAITING'); })
      .catch(() => {});
    navigator.serviceWorker.addEventListener('controllerchange', () => {
      // A new worker can take fetches, but never reload over an import or an open library.
    });
  }
  migrateIdbAudio().catch(() => {});
  window.__music = {
    version: APP_VERSION,
    get songs() { return songs; },
    get playlists() { return playlists; },
    get player() { return player; },
    get lastReport() { return S.lastReport; },
    importFiles,
    syncScreen,
  };
}

init();
