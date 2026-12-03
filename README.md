# Music

Offline music player for files you already own. It is a mobile-first PWA styled after the YouTube Music Android app: dark theme, bottom navigation, shelves, a mini player, and a full-screen now playing view. Nothing is streamed.

Add songs with **Add music** (files or a folder) or by dropping them on the page. Audio is copied into the browser’s private file system, and the song list is kept both in IndexedDB and in that file storage. Playback continues through the list when a song ends, including with the screen off. The Media Session API drives the lock-screen controls.

Open Library → Settings to see storage use, quota, whether persistent storage is granted, and the version (**Music v6**). Audio is stored in the browser’s private file system. A folder import shows progress, the real reason a file failed, and can be continued if it is interrupted. Song titles can hide “- YouTube” and similar download junk without changing the stored tags.

Install it from Chrome with **Install app** / **Add to Home screen**. Fully close and reopen the app once after an update. The service worker cache is `music-v6`. A file the phone does not deliver within a few seconds is skipped instead of freezing the import.

```bash
node --test
```
