package com.kua.miguel.mobdeve.s11.argamosakuamp.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Part of a picture, as fractions of its width and height. */
data class Crop(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * Photos live in the app's private folder, one folder per account. Pictures are drawn again before they are kept,
 * so the place and camera details stored inside a photo are never saved or uploaded.
 */
class PhotoFiles(private val context: Context) {
    private fun folder(owner: String) = File(context.filesDir, "photos/$owner").apply { mkdirs() }
    fun file(owner: String, name: String) = File(folder(owner), name)

    /** Where the camera app writes its picture. Only this folder is shared, and only for that one picture. */
    fun cameraFile(): File = File(context.cacheDir, "camera").apply { mkdirs() }.let { dir ->
        dir.listFiles()?.forEach { it.delete() }
        File(dir, "${UUID.randomUUID()}.jpg")
    }

    /** The picture the right way up, no larger than [max] pixels on its long side. Null when it cannot be read. */
    suspend fun read(uri: Uri, max: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, size) }
            if (size.outWidth <= 0) return@withContext null
            val turn = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
            var sample = 1
            while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= max) sample *= 2
            val raw = resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                ?: return@withContext null
            val scale = minOf(1f, max.toFloat() / maxOf(raw.width, raw.height))
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postScale(scale, scale); postRotate(turn.toFloat()) }, true)
        }.getOrNull()
    }

    /** Saves [picture], or the [crop] of it, and returns the new file's name. */
    suspend fun save(owner: String, picture: Bitmap, crop: Crop?, quality: PhotoQuality): String? = withContext(Dispatchers.IO) {
        runCatching {
            var b = picture
            if (crop != null) {
                val x = (crop.left * b.width).toInt().coerceIn(0, b.width - 1)
                val y = (crop.top * b.height).toInt().coerceIn(0, b.height - 1)
                b = Bitmap.createBitmap(b, x, y, (crop.width * b.width).toInt().coerceIn(1, b.width - x), (crop.height * b.height).toInt().coerceIn(1, b.height - y))
            }
            val scale = quality.pixels.toFloat() / maxOf(b.width, b.height)
            if (scale < 1) b = Bitmap.createScaledBitmap(b, (b.width * scale).toInt().coerceAtLeast(1), (b.height * scale).toInt().coerceAtLeast(1), true)
            val name = "${UUID.randomUUID()}.jpg"
            file(owner, name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, quality.jpeg, it) }
            name
        }.getOrNull()
    }

    /** A small copy for the screen. */
    fun thumb(file: File, max: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        if (size.outWidth <= 0) return null
        var sample = 1
        while (minOf(size.outWidth, size.outHeight) / (sample * 2) >= max) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Takes the photos made before signing in along to the account. */
    fun move(from: String, to: String) {
        folder(from).listFiles()?.forEach { f -> val t = file(to, f.name); if (!f.renameTo(t)) { f.copyTo(t, true); f.delete() } }
    }

    fun deleteAll(owner: String) { folder(owner).deleteRecursively() }
}
