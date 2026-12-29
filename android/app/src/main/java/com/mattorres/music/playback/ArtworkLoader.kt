package com.mattorres.music.playback

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Collections

object ArtworkLoader {
    const val AUTHORITY = "com.mattorres.music.artwork"
    private const val MAX_BYTES = 8 * 1024 * 1024

    private val bitmaps = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }
    private val missing = Collections.synchronizedSet(HashSet<String>())
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    fun contentUri(songId: String, sourceUri: String, albumId: Long): Uri =
        Uri.parse("content://$AUTHORITY/cover").buildUpon()
            .appendQueryParameter("id", songId)
            .appendQueryParameter("src", sourceUri)
            .appendQueryParameter("album", albumId.toString())
            .build()

    fun clearMissing() {
        missing.clear()
    }

    /** A dark tint sampled from album art, safe to use as a backdrop. */
    fun accentArgb(bitmap: Bitmap): Int {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return 0xFF4A1520.toInt()
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0
        val xs = intArrayOf(w / 6, w / 2, (w * 5) / 6).map { it.coerceIn(0, w - 1) }
        val ys = intArrayOf(h / 6, h / 2, (h * 5) / 6).map { it.coerceIn(0, h - 1) }
        for (y in ys) {
            for (x in xs) {
                val pixel = bitmap.getPixel(x, y)
                r += android.graphics.Color.red(pixel)
                g += android.graphics.Color.green(pixel)
                b += android.graphics.Color.blue(pixel)
                n += 1
            }
        }
        if (n == 0) return 0xFF4A1520.toInt()
        val rr = ((r / n) * 0.42f).toInt().coerceIn(32, 130)
        val gg = ((g / n) * 0.30f).toInt().coerceIn(8, 72)
        val bb = ((b / n) * 0.30f).toInt().coerceIn(10, 84)
        return android.graphics.Color.rgb(rr, gg, bb)
    }

    fun bitmap(context: Context, songId: String, sourceUri: String, albumId: Long, maxPx: Int): Bitmap? {
        val key = "$songId@$maxPx"
        bitmaps.get(key)?.let { return it }
        val file = ensureFile(context, songId, sourceUri, albumId) ?: return null
        val bytes = file.readBytes()
        val decoded = decode(bytes, maxPx) ?: return null
        bitmaps.put(key, decoded)
        return decoded
    }

    fun ensureFile(context: Context, songId: String, sourceUri: String, albumId: Long): File? {
        val hash = hash(songId)
        if (missing.contains(hash)) return null
        val dir = File(context.cacheDir, "artwork").apply { mkdirs() }
        val file = File(dir, "$hash.img")
        val lock = locks.getOrPut(hash) { Any() }
        synchronized(lock) {
            if (file.length() > 32) {
                file.setLastModified(System.currentTimeMillis())
                return file
            }
            val bytes = extract(context, sourceUri, albumId)
            if (bytes == null || bytes.isEmpty()) {
                missing.add(hash)
                return null
            }
            file.writeBytes(bytes)
            trim(dir)
            return file
        }
    }

    private fun extract(context: Context, sourceUri: String, albumId: Long): ByteArray? {
        if (albumId > 0) {
            val artUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
            try {
                context.contentResolver.openInputStream(artUri)?.use { stream ->
                    readLimited(stream)?.let { return it }
                }
            } catch (_: Exception) {
            }
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(sourceUri))
            return retriever.embeddedPicture
        } catch (_: Exception) {
            return null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun readLimited(stream: java.io.InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_BYTES) return null
            out.write(buf, 0, n)
        }
        return if (out.size() == 0) null else out.toByteArray()
    }

    private fun decode(bytes: ByteArray, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun trim(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= 180) return
        val extra = (files.size - 140).coerceAtLeast(0)
        if (extra == 0) return
        files.sortedBy { it.lastModified() }.take(extra).forEach { it.delete() }
    }

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
