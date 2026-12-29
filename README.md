# Music

Offline music player for files you already own. The phone install is a native Android app (**Music v11**). The site is still the mobile-first PWA styled after the YouTube Music Android app: dark theme, bottom navigation, shelves, a mini player, and a full-screen now playing view. Nothing is streamed.

## Android app

The Android app reads songs straight from the device. It does not copy them into app storage, so Android will not evict the library. It plays `.mp3`, `.m4a`, `.wav`, `.flac`, `.ogg`, `.aac`, and `.opus` from the **Music** folder and its subfolders, plus any folder you pick. Playback runs on an in-process ExoPlayer, so tapping a song starts immediately. A Media3 session and foreground service are attached when Android allows them, which keeps playback going with the screen locked and answers lock-screen, notification, and Bluetooth controls.

The layout follows the same dark YouTube Music style on a narrow cover screen, a nearly square unfolded foldable, and a tablet. Home groups songs by artist across every scanned folder, and **Most replayed** learns which tracks you play most. Tiles shrink on press, and Now Playing rises from the mini-player and can be swiped back down.

Download `music-player-v11.apk` from the [Music for Android](https://github.com/mattorres715/music-player/releases/tag/music-android) release, or from the **Build Android APK** workflow artifacts. Open the file on the phone and allow install from that source. Then:

1. Open Music and allow music access and notifications.
2. Songs already in the Music folder show up. Use **Add music → Pick a folder** for another directory, and **Rescan** after copying new files onto the phone.
3. On a Samsung phone, set Music → Battery → Unrestricted so a long drive does not freeze playback.

Removing the app does not delete those audio files.

## Web app

Add songs with **Add music** (files or a folder) or by dropping them on the page. Audio is copied into the browser’s private file system, and the song list is kept both in IndexedDB and in that file storage. Playback continues through the list when a song ends, including with the screen off. The Media Session API drives the lock-screen controls.

Open Library → Settings to see storage use, quota, whether persistent storage is granted, and the version (**Music v6**). Audio is stored in the browser’s private file system. A folder import shows progress, the real reason a file failed, and can be continued if it is interrupted. Song titles can hide “- YouTube” and similar download junk without changing the stored tags.

Install it from Chrome with **Install app** / **Add to Home screen**. Fully close and reopen the app once after an update. The service worker cache is `music-v6`. A file the phone does not deliver within a few seconds is skipped instead of freezing the import.

```bash
node --test
```
