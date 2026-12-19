package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.CapturedMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MediaStoreRepository(private val context: Context) {

    private val resolver = context.contentResolver
    private val folderRelative = "${Environment.DIRECTORY_DCIM}/OpticaPro"
    private val dateFormatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)

    suspend fun saveJpegBitmap(
        bitmap: Bitmap,
        quality: Int = 96,
        filterName: String,
        zoomLabel: String
    ): CapturedMedia? = withContext(Dispatchers.IO) {
        val timestamp = System.currentTimeMillis()
        val displayName = "OPTICA_${dateFormatter.format(Date(timestamp))}.jpg"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.WIDTH, bitmap.width)
            put(MediaStore.Images.Media.HEIGHT, bitmap.height)
            put(MediaStore.Images.Media.DATE_ADDED, timestamp / 1000L)
            put(MediaStore.Images.Media.DATE_TAKEN, timestamp)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, folderRelative)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri: Uri = try {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        } catch (_: Throwable) {
            null
        } ?: return@withContext null

        try {
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(70, 100), out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, finalizeValues, null, null)
            }
            CapturedMedia(
                uri = uri,
                displayName = displayName,
                isVideo = false,
                timestampMs = timestamp,
                width = bitmap.width,
                height = bitmap.height,
                filterName = filterName,
                zoomLabel = zoomLabel
            )
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    fun createTempVideoFile(): File {
        val dir = File(context.cacheDir, "videos").apply { mkdirs() }
        return File(dir, "OPTICA_TMP_${System.currentTimeMillis()}.mp4")
    }

    suspend fun commitVideoFileToGallery(
        tempFile: File,
        width: Int,
        height: Int,
        durationSec: Long,
        zoomLabel: String
    ): CapturedMedia? = withContext(Dispatchers.IO) {
        if (!tempFile.exists() || tempFile.length() == 0L) {
            tempFile.delete()
            return@withContext null
        }

        val timestamp = System.currentTimeMillis()
        val displayName = "OPTICA_VID_${dateFormatter.format(Date(timestamp))}.mp4"

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.WIDTH, width)
            put(MediaStore.Video.Media.HEIGHT, height)
            put(MediaStore.Video.Media.DURATION, durationSec * 1000L)
            put(MediaStore.Video.Media.DATE_ADDED, timestamp / 1000L)
            put(MediaStore.Video.Media.DATE_TAKEN, timestamp)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, folderRelative)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val uri: Uri = try {
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        } catch (_: Throwable) {
            null
        } ?: run {
            tempFile.delete()
            return@withContext null
        }

        try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(tempFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, finalizeValues, null, null)
            }
            tempFile.delete()
            CapturedMedia(
                uri = uri,
                displayName = displayName,
                isVideo = true,
                timestampMs = timestamp,
                width = width,
                height = height,
                filterName = "VIDEO",
                zoomLabel = zoomLabel,
                durationSec = durationSec
            )
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            tempFile.delete()
            null
        }
    }

    suspend fun deleteMedia(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            resolver.delete(uri, null, null) > 0
        } catch (_: Throwable) {
            false
        }
    }
}
