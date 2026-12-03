function shuffleInPlace(list) {
  for (let i = list.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [list[i], list[j]] = [list[j], list[i]];
  }
  return list;
}

async function artworkDataUrl(blob) {
  const bmp = await createImageBitmap(blob);
  const size = 512;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d');
  ctx.fillStyle = '#111';
  ctx.fillRect(0, 0, size, size);
  const scale = Math.max(size / bmp.width, size / bmp.height);
  const w = bmp.width * scale;
  const h = bmp.height * scale;
  ctx.drawImage(bmp, (size - w) / 2, (size - h) / 2, w, h);
  if (bmp.close) bmp.close();
  return canvas.toDataURL('image/jpeg', 0.8);
}

function setHandler(name, fn) {
  try {
    navigator.mediaSession.setActionHandler(name, fn);
  } catch {
    /* this action isn't supported here */
  }
}

export function createPlayer({ audio, getSong, getAudio, getArt, onChange, onDuration, onError }) {
  const player = {
    queue: [],
    order: [],
    index: 0,
    currentId: null,
    shuffle: false,
    repeat: 'off',
    playing: false,
    pendingSeek: 0,
    gen: 0,
    failCount: 0,
    url: null,
    sessionToken: 0,
  };

  let standby = document.createElement('audio');
  standby.preload = 'auto';
  standby.playsInline = true;
  standby.setAttribute('playsinline', '');
  standby.setAttribute('aria-hidden', 'true');
  standby.style.cssText = 'position:fixed;width:0;height:0;opacity:0;pointer-events:none';
  document.body.appendChild(standby);

  audio.preload = 'auto';
  audio.playsInline = true;
  audio.setAttribute('playsinline', '');
  let active = audio;

  Object.defineProperty(player, 'media', { get() { return active; } });

  function emit(kind) {
    onChange(kind);
  }

  function clampTime(t) {
    const d = active.duration;
    if (!Number.isFinite(t) || t < 0) return 0;
    if (Number.isFinite(d) && d > 0) return Math.min(t, Math.max(0, d - 0.05));
    return t;
  }

  function syncPosition() {
    if (!('mediaSession' in navigator) || !navigator.mediaSession.setPositionState) return;
    const d = active.duration;
    if (!Number.isFinite(d) || d <= 0) return;
    try {
      navigator.mediaSession.setPositionState({
        duration: d,
        playbackRate: active.playbackRate || 1,
        position: Math.min(Math.max(0, active.currentTime || 0), d),
      });
    } catch {
      /* ignore racey position updates */
    }
  }

  function syncPlaybackState() {
    if (!('mediaSession' in navigator)) return;
    try {
      navigator.mediaSession.playbackState = player.playing ? 'playing' : 'paused';
    } catch { /* ignore */ }
  }

  async function updateSession() {
    if (!('mediaSession' in navigator)) return;
    const song = player.currentId ? getSong(player.currentId) : null;
    const token = ++player.sessionToken;
    if (!song) {
      try { navigator.mediaSession.metadata = null; } catch { /* ignore */ }
      return;
    }
    const base = { title: song.title || 'Unknown', artist: song.artist || '', album: song.album || '' };
    try {
      navigator.mediaSession.metadata = new MediaMetadata(base);
    } catch { /* ignore */ }
    syncPlaybackState();
    if (!song.artKey) return;
    try {
      const rec = await getArt(song.artKey);
      if (!rec?.blob || token !== player.sessionToken) return;
      const src = await artworkDataUrl(rec.blob);
      if (token !== player.sessionToken) return;
      navigator.mediaSession.metadata = new MediaMetadata({
        ...base,
        artwork: [{ src, sizes: '512x512', type: 'image/jpeg' }],
      });
      syncPosition();
    } catch {
      /* art is optional for the notification */
    }
  }

  let prepared = null;
  let prepareToken = 0;
  let preparingId = null;

  function upcomingId() {
    if (!player.queue.length || player.repeat === 'one') return null;
    if (player.index + 1 < player.queue.length) return player.queue[player.index + 1];
    if (player.repeat === 'all' && player.queue.length > 1) return player.queue[0];
    return null;
  }

  function clearStandby() {
    if (prepared?.url) URL.revokeObjectURL(prepared.url);
    prepared = null;
    player.preparedId = null;
    if (standby.dataset.blob) {
      standby.removeAttribute('src');
      delete standby.dataset.blob;
      try { standby.load(); } catch { /* ignore */ }
    }
  }

  async function prepareAhead() {
    const id = upcomingId();
    if (!id) {
      prepareToken += 1;
      preparingId = null;
      clearStandby();
      return;
    }
    if (prepared?.id === id && standby.dataset.blob === prepared.url) return;
    if (preparingId === id) return;
    const token = ++prepareToken;
    preparingId = id;
    let blob;
    try { blob = await getAudio(id); } catch { return; }
    finally { if (preparingId === id) preparingId = null; }
    if (token !== prepareToken || upcomingId() !== id) return;
    if (!blob || !blob.size) return;
    const url = URL.createObjectURL(blob);
    if (prepared?.url && prepared.url !== url) URL.revokeObjectURL(prepared.url);
    prepared = { id, url };
    player.preparedId = id;
    standby.dataset.blob = url;
    // Decode the next song now, while this one is still playing.
    standby.src = url;
  }

  function engage(el, id, url, autoplay, my) {
    const outgoing = active;
    const previous = outgoing === el ? null : player.url;
    el.volume = outgoing.volume;
    el.loop = player.repeat === 'one';
    if (el.dataset.blob !== url) el.src = url;
    active = el;
    if (outgoing !== el) standby = outgoing;
    player.url = url;
    player.currentId = id;
    player.index = Math.max(0, player.queue.indexOf(id));
    player.lastAdvance = outgoing === el ? 'direct' : 'prepared';
    let started = Promise.resolve();
    if (autoplay) {
      try { started = el.play() || Promise.resolve(); } catch (err) { started = Promise.reject(err); }
    }
    if (outgoing !== el) {
      try { outgoing.pause(); } catch { /* ignore */ }
      outgoing.removeAttribute('src');
      delete outgoing.dataset.blob;
      try { outgoing.load(); } catch { /* ignore */ }
    }
    delete el.dataset.blob;
    emit('track');
    updateSession();
    prepareAhead();
    const finish = () => {
      if (previous && previous !== url) URL.revokeObjectURL(previous);
      prepareAhead();
    };
    if (!autoplay) {
      player.playing = false;
      emit('state');
      finish();
      return Promise.resolve();
    }
    return Promise.resolve(started).then(() => {
      if (my != null && my !== player.gen) return;
      player.failCount = 0;
      finish();
    }).catch((err) => {
      if (my != null && my !== player.gen) return;
      finish();
      if (err && err.name === 'AbortError') return;
      if (err && err.name === 'NotAllowedError') {
        player.playing = false;
        emit('state');
        return;
      }
      fail(id, err);
    });
  }

  async function playIndex(i, autoplay = true) {
    if (!player.queue.length) return;
    if (i < 0) i = 0;
    if (i >= player.queue.length) i = player.queue.length - 1;
    const id = player.queue[i];
    const my = ++player.gen;
    player.index = i;
    player.currentId = id;
    emit('track');
    if (prepared && prepared.id === id && standby.dataset.blob === prepared.url) {
      const url = prepared.url;
      prepared = null;
      player.preparedId = null;
      await engage(standby, id, url, autoplay, my);
      return;
    }
    let blob;
    try {
      blob = await getAudio(id);
    } catch (err) {
      if (my !== player.gen) return;
      fail(id, err);
      return;
    }
    if (my !== player.gen) return;
    if (!blob || !blob.size) {
      fail(id, new Error('missing audio'));
      return;
    }
    const nextUrl = URL.createObjectURL(blob);
    const previous = player.url;
    player.url = nextUrl;
    active.src = nextUrl;
    try {
      await new Promise((resolve, reject) => {
        let settled = false;
        const ok = () => { if (settled) return; settled = true; cleanup(); resolve(); };
        const bad = () => { if (settled) return; settled = true; cleanup(); reject(active.error || new Error('audio error')); };
        const cleanup = () => {
          active.removeEventListener('loadedmetadata', ok);
          active.removeEventListener('error', bad);
        };
        active.addEventListener('loadedmetadata', ok);
        active.addEventListener('error', bad);
        if (active.readyState >= 1) ok();
      });
    } catch (err) {
      if (my !== player.gen) return;
      fail(id, err);
      return;
    }
    if (my !== player.gen) return;
    if (Number.isFinite(active.duration) && active.duration > 0) onDuration(id, active.duration);
    if (player.pendingSeek) {
      try { active.currentTime = clampTime(player.pendingSeek); } catch { /* ignore */ }
      player.pendingSeek = 0;
    }
    updateSession();
    prepareAhead();
    if (!autoplay) {
      player.playing = false;
      emit('state');
      return;
    }
    try {
      await active.play();
      player.failCount = 0;
      if (previous && previous !== nextUrl) URL.revokeObjectURL(previous);
    } catch (err) {
      if (my !== player.gen) return;
      if (err && err.name === 'NotAllowedError') {
        player.playing = false;
        emit('state');
        return;
      }
      fail(id, err);
    }
  }

  function playPreparedNext() {
    if (player.repeat === 'one') {
      try { active.currentTime = 0; } catch { /* ignore */ }
      const started = active.play();
      if (started && started.catch) started.catch(() => {});
      player.lastAdvance = 'repeat';
      return true;
    }
    const id = upcomingId();
    if (!id) {
      player.playing = false;
      emit('state');
      player.lastAdvance = 'end';
      return true;
    }
    if (!prepared || prepared.id !== id || standby.dataset.blob !== prepared.url) return false;
    const url = prepared.url;
    const el = standby;
    prepared = null;
    player.preparedId = null;
    player.gen += 1;
    player.lastAdvance = 'prepared';
    engage(el, id, url, true, player.gen);
    return true;
  }

  function fail(id, err) {
    // A playback error must never delete the saved song or its file.
    onError(id, err);
    player.failCount += 1;
    if (player.failCount <= 6 && player.index < player.queue.length - 1) {
      playIndex(player.index + 1);
    } else {
      player.playing = false;
      emit('state');
    }
  }

  function rebuildQueue(startId) {
    const ids = player.order.slice();
    if (player.shuffle) {
      const rest = ids.filter((id) => id !== startId);
      shuffleInPlace(rest);
      player.queue = startId ? [startId, ...rest] : rest;
    } else {
      player.queue = ids;
    }
    player.index = Math.max(0, player.queue.indexOf(startId));
    player.currentId = startId || player.queue[0] || null;
  }

  player.playIds = (ids, startId, opts = {}) => {
    const clean = [];
    const seen = new Set();
    for (const id of ids) {
      if (!id || seen.has(id) || !getSong(id)) continue;
      seen.add(id);
      clean.push(id);
    }
    if (!clean.length) return;
    if (opts.shuffle != null) player.shuffle = !!opts.shuffle;
    player.order = clean;
    const start = startId && clean.includes(startId) ? startId : clean[0];
    player.failCount = 0;
    rebuildQueue(start);
    playIndex(Math.max(0, player.queue.indexOf(start)));
  };

  player.toggle = async () => {
    if (!player.currentId) return;
    if (!active.src) {
      await playIndex(player.index);
      return;
    }
    if (active.paused) {
      try { await active.play(); } catch { /* gesture or decode */ }
    } else {
      active.pause();
    }
  };

  player.next = () => {
    if (!player.queue.length) return;
    if (player.index < player.queue.length - 1) playIndex(player.index + 1);
    else if (player.repeat === 'all') playIndex(0);
    else {
      active.pause();
      try { active.currentTime = 0; } catch { /* ignore */ }
    }
  };

  player.prev = () => {
    if (!player.queue.length) return;
    if ((active.currentTime || 0) > 3) {
      active.currentTime = 0;
      return;
    }
    if (player.index > 0) playIndex(player.index - 1);
    else if (player.repeat === 'all') playIndex(player.queue.length - 1);
    else active.currentTime = 0;
  };

  player.seek = (t) => {
    if (!active.src && player.currentId) {
      player.pendingSeek = t;
      playIndex(player.index);
      return;
    }
    try { active.currentTime = clampTime(t); } catch { /* ignore */ }
    syncPosition();
    emit('time');
  };

  player.toggleShuffle = () => {
    player.shuffle = !player.shuffle;
    const cur = player.currentId;
    if (!player.order.length) {
      emit('state');
      return;
    }
    rebuildQueue(cur);
    emit('queue');
    prepareAhead();
  };

  player.cycleRepeat = () => {
    player.repeat = player.repeat === 'off' ? 'all' : player.repeat === 'all' ? 'one' : 'off';
    active.loop = player.repeat === 'one';
    if (player.repeat === 'one') clearStandby();
    else prepareAhead();
    emit('state');
  };

  player.playNext = (id) => {
    if (!getSong(id)) return;
    if (!player.currentId) {
      player.playIds([id], id);
      return;
    }
    player.queue = player.queue.filter((x, idx) => x !== id || idx === player.index);
    player.order = player.order.filter((x) => x !== id);
    player.queue.splice(player.index + 1, 0, id);
    const oi = player.order.indexOf(player.currentId);
    player.order.splice(oi < 0 ? player.order.length : oi + 1, 0, id);
    emit('queue');
    prepareAhead();
  };

  player.enqueue = (id) => {
    if (!getSong(id)) return;
    if (!player.currentId) {
      player.playIds([id], id);
      return;
    }
    if (!player.queue.includes(id)) player.queue.push(id);
    if (!player.order.includes(id)) player.order.push(id);
    emit('queue');
    prepareAhead();
  };

  player.removeAt = (index) => {
    if (index < 0 || index >= player.queue.length || index === player.index) return;
    const id = player.queue[index];
    player.queue.splice(index, 1);
    if (index < player.index) player.index--;
    const oi = player.order.indexOf(id);
    if (oi >= 0) player.order.splice(oi, 1);
    emit('queue');
    prepareAhead();
  };

  player.jump = (index) => {
    if (index < 0 || index >= player.queue.length) return;
    player.failCount = 0;
    playIndex(index);
  };

  player.removeSong = (id) => {
    const wasCurrent = player.currentId === id;
    const wasPlaying = player.playing;
    player.queue = player.queue.filter((x) => x !== id);
    player.order = player.order.filter((x) => x !== id);
    if (!player.queue.length) {
      player.clear();
      return Promise.resolve();
    }
    if (wasCurrent) {
      player.index = Math.min(player.index, player.queue.length - 1);
      return playIndex(player.index, wasPlaying);
    }
    player.index = Math.max(0, player.queue.indexOf(player.currentId));
    emit('queue');
    return Promise.resolve();
  };

  player.clear = () => {
    player.gen += 1;
    active.pause();
    active.removeAttribute('src');
    standby.pause();
    standby.removeAttribute('src');
    delete standby.dataset.blob;
    try { active.load(); } catch { /* ignore */ }
    clearStandby();
    if (player.url) URL.revokeObjectURL(player.url);
    player.url = null;
    player.queue = [];
    player.order = [];
    player.currentId = null;
    player.index = 0;
    player.playing = false;
    updateSession();
    emit('track');
  };

  player.setVolume = (v) => {
    const vol = Math.min(1, Math.max(0, v));
    active.volume = vol;
    standby.volume = vol;
    emit('state');
  };

  player.snapshot = () => ({
    queue: player.queue,
    order: player.order,
    index: player.index,
    shuffle: player.shuffle,
    repeat: player.repeat,
    time: active.currentTime || 0,
    volume: active.volume,
    currentId: player.currentId,
  });

  player.restore = (data, has) => {
    if (!data || !data.currentId || !has(data.currentId)) return;
    const queue = (data.queue || []).filter(has);
    const order = (data.order && data.order.length ? data.order : queue).filter(has);
    if (!queue.includes(data.currentId)) queue.unshift(data.currentId);
    player.queue = queue;
    player.order = order.length ? order : queue.slice();
    player.currentId = data.currentId;
    player.index = Math.max(0, player.queue.indexOf(data.currentId));
    player.shuffle = !!data.shuffle;
    player.repeat = data.repeat === 'all' || data.repeat === 'one' ? data.repeat : 'off';
    active.loop = player.repeat === 'one';
    active.volume = typeof data.volume === 'number' ? data.volume : 1;
    standby.volume = active.volume;
    player.pendingSeek = data.time || 0;
    player.playing = false;
    emit('track');
  };

  function watch(el) {
    el.addEventListener('play', () => {
      if (el !== active) return;
      player.playing = true;
      syncPlaybackState();
      emit('state');
    });
    el.addEventListener('pause', () => {
      if (el !== active) return;
      player.playing = false;
      syncPlaybackState();
      emit('state');
    });
    el.addEventListener('timeupdate', () => {
      if (el !== active) return;
      syncPosition();
      emit('time');
    });
    el.addEventListener('loadedmetadata', () => {
      if (!Number.isFinite(el.duration) || el.duration <= 0) return;
      if (el === active && player.currentId) onDuration(player.currentId, el.duration);
      else if (el === standby && prepared?.id) onDuration(prepared.id, el.duration);
    });
    el.addEventListener('ended', () => {
      if (el !== active) return;
      // play() has to run in this turn. Waiting on storage first makes Android
      // reject the next song, so playback stops after one track.
      if (playPreparedNext()) return;
      player.lastAdvance = 'fallback';
      if (player.index < player.queue.length - 1) playIndex(player.index + 1);
      else if (player.repeat === 'all' && player.queue.length) playIndex(0);
      else {
        player.playing = false;
        emit('state');
      }
    });
  }
  watch(audio);
  watch(standby);

  if ('mediaSession' in navigator) {
    setHandler('play', () => player.toggle());
    setHandler('pause', () => active.pause());
    setHandler('stop', () => active.pause());
    setHandler('previoustrack', () => player.prev());
    setHandler('nexttrack', () => player.next());
    setHandler('seekto', (d) => {
      if (d && typeof d.seekTime === 'number') player.seek(d.seekTime);
    });
    setHandler('seekbackward', (d) => {
      const off = d && d.seekOffset ? d.seekOffset : 10;
      player.seek((active.currentTime || 0) - off);
    });
    setHandler('seekforward', (d) => {
      const off = d && d.seekOffset ? d.seekOffset : 10;
      player.seek((active.currentTime || 0) + off);
    });
  }

  return player;
}
