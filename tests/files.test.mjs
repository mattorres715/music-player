import assert from 'node:assert/strict';
import test from 'node:test';
import { decideAudio, describeIOError, fileResumeKey, folderStats, mergeFileLists, relativePath, songResumeKey, stampPath, walkEntries } from '../js/files.js';

function file(name, type = '', path = '') {
  const f = new File([new Uint8Array([1, 2, 3])], name, { type });
  if (path) stampPath(f, path);
  return f;
}

test('playable extensions are accepted even when Android labels them octet-stream', () => {
  for (const name of ['a.mp3', 'b.m4a', 'c.flac', 'd.wav', 'e.aac', 'f.ogg', 'g.opus', 'h.aiff', 'i.MP3']) {
    const decision = decideAudio(file(name, 'application/octet-stream'));
    assert.equal(decision.accept, true, name);
    assert.ok(decision.mime.startsWith('audio/') || decision.mime === 'audio/ogg', name);
  }
});

test('artwork, playlists, and formats Chrome cannot play are explained', () => {
  assert.match(decideAudio(file('cover.jpg')).reason, /isn’t an audio file/);
  assert.match(decideAudio(file('set.m3u')).reason, /isn’t an audio file/);
  assert.match(decideAudio(file('old.wma', 'audio/x-ms-wma')).reason, /WMA/);
  assert.match(decideAudio(file('bought.m4p')).reason, /DRM/);
  assert.match(decideAudio(file('disc.dsf')).reason, /DSD/);
  assert.equal(decideAudio(file('mystery')).accept, false);
});

test('audio MIME without a useful extension is still accepted', () => {
  const decision = decideAudio(file('Track Name', 'audio/mpeg'));
  assert.equal(decision.accept, true);
  assert.equal(decision.mime, 'audio/mpeg');
});

test('read errors become plain sentences and keep the error name', () => {
  assert.match(describeIOError({ name: 'NotReadableError' }), /couldn’t read/i);
  assert.match(describeIOError({ name: 'QuotaExceededError' }), /storage is full/i);
  assert.match(describeIOError({ name: 'DataCloneError' }), /wouldn’t copy/);
  assert.equal(describeIOError({ name: 'UnknownError', message: 'An unknown error occurred within the file system.' }), 'The phone rejected the copy.');
  assert.match(describeIOError({ name: 'StallError' }), /didn’t deliver/i);
});

test('nested folder walk visits every subfolder, in batches of 100', async () => {
  const genres = ['House', 'Techno', 'Disco', 'Laptop Library'];
  function mockFile(path) {
    const name = path.split('/').pop();
    return {
      isFile: true,
      isDirectory: false,
      name,
      file(ok) { ok(file(name, 'audio/mpeg', path)); },
    };
  }
  function mockDir(name, children) {
    return {
      isFile: false,
      isDirectory: true,
      name,
      createReader() {
        let index = 0;
        return {
          readEntries(ok) {
            const batch = children.slice(index, index + 100);
            index += batch.length;
            ok(batch);
          },
        };
      },
    };
  }

  const genreDirs = genres.map((genre) => {
    const crates = [0, 1, 2, 3].map((crate) => {
      const tracks = [];
      for (let i = 0; i < 70; i++) tracks.push(mockFile(`${genre}/crate-${crate}/track-${i}.mp3`));
      return mockDir(`crate-${crate}`, tracks);
    });
    return mockDir(genre, crates);
  });

  const found = await walkEntries([mockDir('Music', genreDirs)]);
  assert.equal(found.length, 4 * 4 * 70);
  const paths = found.map((item) => relativePath(item));
  assert.ok(paths.some((p) => p === 'Music/House/crate-0/track-0.mp3'));
  assert.ok(paths.some((p) => p === 'Music/Techno/crate-3/track-69.mp3'));
  assert.ok(paths.some((p) => p === 'Music/Laptop Library/crate-1/track-10.mp3'));
  assert.equal(new Set(paths).size, paths.length);
  const stats = folderStats(found);
  assert.equal(stats.folderCount, 16);
  assert.equal(stats.nestedFiles, found.length);
});

test('resume key uses path, name, and size, not the modification time', () => {
  const first = file('track.mp3', 'audio/mpeg', 'House/track.mp3');
  const later = file('track.mp3', 'audio/mpeg', 'House/track.mp3');
  assert.equal(fileResumeKey(first, 1200), fileResumeKey(later, 1200));
  assert.notEqual(fileResumeKey(first, 1200), fileResumeKey(file('track.mp3', 'audio/mpeg', 'Techno/track.mp3'), 1200));
  assert.equal(songResumeKey({ path: 'House/track.mp3', filename: 'track.mp3', size: 1200 }), fileResumeKey(first, 1200));
});

test('merge keeps same song names that live in different folders', () => {
  const a = file('track.mp3', 'audio/mpeg', 'House/track.mp3');
  const b = file('track.mp3', 'audio/mpeg', 'Laptop Library/track.mp3');
  const merged = mergeFileLists([a], [a, b]);
  assert.equal(merged.length, 2);
  assert.deepEqual(merged.map(relativePath).sort(), ['House/track.mp3', 'Laptop Library/track.mp3']);
});
