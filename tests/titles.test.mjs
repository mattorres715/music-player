import assert from 'node:assert/strict';
import test from 'node:test';
import { buildIndex, searchLibrary } from '../js/library.js';
import { cleanTrackText, displayFields } from '../js/titles.js';

test('strips youtube and bracket noise but keeps feat, remix, and live', () => {
  assert.equal(cleanTrackText('Drake feat. James Fauntleroy - YouTube'), 'Drake feat. James Fauntleroy');
  assert.equal(cleanTrackText('If I Was Your Man - YouTube'), 'If I Was Your Man');
  assert.equal(cleanTrackText('Siempre Me Quedara - YouTube - YouTube'), 'Siempre Me Quedara');
  assert.equal(cleanTrackText('Ne-Yo So Sick [lyrics]'), 'Ne-Yo So Sick');
  assert.equal(cleanTrackText('Song (Official Audio)'), 'Song');
  assert.equal(cleanTrackText('Song (official audio)'), 'Song');
  assert.equal(cleanTrackText('Song (Audio)'), 'Song');
  assert.equal(cleanTrackText('Song (Official Video)'), 'Song');
  assert.equal(cleanTrackText('Song (Official Music Video)'), 'Song');
  assert.equal(cleanTrackText('Song (Lyrics)'), 'Song');
  assert.equal(cleanTrackText('Song (Lyric Video)'), 'Song');
  assert.equal(cleanTrackText('Song [Official Audio]'), 'Song');
  assert.equal(cleanTrackText('Song (HD)'), 'Song');
  assert.equal(cleanTrackText('Song (Visualizer)'), 'Song');
  assert.equal(cleanTrackText('Song (feat. X)'), 'Song (feat. X)');
  assert.equal(cleanTrackText('Song (Remix)'), 'Song (Remix)');
  assert.equal(cleanTrackText('Song (Live)'), 'Song (Live)');
  assert.equal(cleanTrackText('_Got Me Singing_'), 'Got Me Singing');
  assert.equal(cleanTrackText('_Got_Me_Singing_'), 'Got Me Singing');
  assert.equal(cleanTrackText('_Got Me Singing_ - YouTube'), 'Got Me Singing');
  assert.equal(cleanTrackText('20260929_152346'), '20260929_152346');
});

test('uses Artist - Title only when the artist is missing', () => {
  const fromName = displayFields({
    title: 'Jon Bellion - Overwhelming - YouTube',
    artist: 'Unknown artist',
    filename: 'Jon Bellion - Overwhelming - YouTube.mp3',
  });
  assert.equal(fromName.artist, 'Jon Bellion');
  assert.equal(fromName.title, 'Overwhelming');

  const fromFile = displayFields({
    title: 'Overwhelming (Live)',
    artist: '',
    filename: 'Jon Bellion - Overwhelming - YouTube.mp3',
  });
  assert.equal(fromFile.artist, 'Jon Bellion');
  assert.equal(fromFile.title, 'Overwhelming (Live)');

  const noSplit = displayFields({
    title: 'Ne-Yo So Sick [lyrics]',
    artist: 'Unknown artist',
    filename: 'Ne-Yo So Sick [lyrics].mp3',
  });
  assert.equal(noSplit.artist, 'Unknown artist');
  assert.equal(noSplit.title, 'Ne-Yo So Sick');

  const feat = displayFields({
    title: 'Drake feat. James Fauntleroy - YouTube',
    artist: 'Unknown artist',
    filename: 'Drake feat. James Fauntleroy - YouTube.mp3',
  });
  assert.equal(feat.title, 'Drake feat. James Fauntleroy');
  assert.equal(feat.artist, 'Unknown artist');

  const known = displayFields({
    title: 'Overwhelming - YouTube',
    artist: 'Jon Bellion',
    filename: 'something.mp3',
  });
  assert.equal(known.artist, 'Jon Bellion');
  assert.equal(known.title, 'Overwhelming');

  const junkTitle = displayFields({
    title: 'YouTube',
    artist: 'Drake feat. James Fauntleroy',
    filename: 'Drake feat. James Fauntleroy - YouTube.mp3',
  });
  assert.equal(junkTitle.title, 'Drake feat. James Fauntleroy');
  assert.equal(junkTitle.artist, 'Drake feat. James Fauntleroy');

  const repeated = displayFields({
    title: 'YouTube - YouTube',
    artist: 'Siempre Me Quedara',
    filename: 'Siempre Me Quedara - YouTube - YouTube.mp3',
  });
  assert.equal(repeated.title, 'Siempre Me Quedara');

  const off = displayFields({
    title: 'If I Was Your Man - YouTube',
    artist: 'Unknown artist',
    filename: 'If I Was Your Man - YouTube.mp3',
  }, false);
  assert.equal(off.title, 'If I Was Your Man - YouTube');
  assert.equal(off.artist, 'Unknown artist');

  const wrapped = displayFields({
    title: '_Got Me Singing_',
    artist: 'Jaafar Jackson',
    filename: '_Got Me Singing_.mp3',
  });
  assert.equal(wrapped.title, 'Got Me Singing');
  assert.equal(wrapped.artist, 'Jaafar Jackson');

  const unknownTag = displayFields({
    title: 'Jaafar Jackson - Got Me Singing',
    artist: '<unknown>',
    filename: 'Jaafar Jackson - Got Me Singing.mp3',
  });
  assert.equal(unknownTag.artist, 'Jaafar Jackson');
  assert.equal(unknownTag.title, 'Got Me Singing');
});

test('search matches the cleaned title and the original text', () => {
  const songs = [{
    id: '1',
    title: 'Jon Bellion - Overwhelming - YouTube',
    artist: 'Unknown artist',
    album: 'Music Number two',
    filename: 'Jon Bellion - Overwhelming - YouTube.mp3',
    addedAt: 1,
  }];
  const index = buildIndex(songs, (song) => {
    const d = displayFields(song, true);
    return { ...song, ...d, albumArtist: d.artist };
  });
  assert.equal(index.artistList.some((artist) => artist.name === 'Jon Bellion'), true);
  assert.equal(index.byId.get('1').title, 'Jon Bellion - Overwhelming - YouTube');
  assert.equal(searchLibrary(index, 'Overwhelming').songs.length, 1);
  assert.equal(searchLibrary(index, 'YouTube').songs.length, 1);
  assert.equal(searchLibrary(index, 'Bellion').songs.length, 1);
});
