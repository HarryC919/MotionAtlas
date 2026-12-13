package com.android.motionatlas.ui

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val SHARED_POSTER_DIR = "shared_posters"
internal const val POSTER_MIME_TYPE = "image/png"
private const val POSTER_GALLERY_SUBDIR = "MotionAtlas"
private const val STALE_POSTER_MAX_AGE_MILLIS = 60L * 60L * 1000L // 1 hour

/** Generates a privacy-safe PNG filename containing no journey names, locations, or coordinates. */
internal fun posterFileName(timestampUtcMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val stamp = Instant.ofEpochMilli(timestampUtcMillis)
        .atZone(zone)
        .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US))
    return "MotionAtlas_Statistics_$stamp.png"
}

/**
 * Removes old temporary shared poster PNGs from the dedicated cache directory while retaining the
 * most recent [keepLatest] files so active Android Sharesheet receivers can finish reading.
 */
internal fun cleanupSharedPosterFiles(
    directory: File,
    nowUtcMillis: Long = System.currentTimeMillis(),
    maxAgeMillis: Long = STALE_POSTER_MAX_AGE_MILLIS,
    keepLatest: Int = 1,
) {
    if (!directory.isDirectory) return
    val allFiles = directory.listFiles()?.filter(File::isFile).orEmpty()
    val (tempFiles, regularFiles) = allFiles.partition { it.name.endsWith(".tmp") }
    tempFiles.forEach(File::delete)
    regularFiles
        .sortedByDescending(File::lastModified)
        .forEachIndexed { index, file ->
            val expired = (nowUtcMillis - file.lastModified()) > maxAgeMillis
            if (index >= keepLatest || expired) {
                file.delete()
            }
        }
}

internal object StatisticsPosterStorage {
    /**
     * Saves the rendered poster PNG to the system gallery under Pictures/MotionAtlas using
     * MediaStore without requiring legacy external storage permissions (minSdk 29).
     */
    fun saveToGallery(context: Context, bitmap: Bitmap, fileName: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, POSTER_MIME_TYPE)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$POSTER_GALLERY_SUBDIR")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Could not create MediaStore entry for statistics poster.")
        try {
            val stream = resolver.openOutputStream(uri)
                ?: throw IOException("Could not open MediaStore output stream.")
            stream.use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    throw IOException("Failed to encode statistics poster PNG.")
                }
                output.flush()
            }
            val published = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            if (resolver.update(uri, published, null, null) != 1) {
                throw IOException("Could not publish statistics poster.")
            }
            return uri
        } catch (failure: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw failure
        }
    }

    /**
     * Writes the rendered poster PNG to app-private cache under shared_posters/ and returns a
     * FileProvider content URI with temporary read grant support.
     */
    @Synchronized
    fun writeForShare(context: Context, bitmap: Bitmap, fileName: String): Uri {
        val dir = File(context.cacheDir, SHARED_POSTER_DIR)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Could not create temporary directory for shared poster.")
        }
        cleanupSharedPosterFiles(dir, keepLatest = 1)

        val uniqueName = "${System.currentTimeMillis()}_$fileName"
        val stagingFile = File(dir, "$uniqueName.tmp")
        val finalFile = File(dir, uniqueName)
        try {
            stagingFile.outputStream().use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    throw IOException("Failed to encode statistics poster PNG for sharing.")
                }
                output.flush()
            }
            if (!stagingFile.renameTo(finalFile)) {
                stagingFile.copyTo(finalFile, overwrite = true)
                stagingFile.delete()
            }
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", finalFile)
        } catch (failure: Throwable) {
            stagingFile.delete()
            finalFile.delete()
            throw failure
        }
    }

    @Synchronized
    fun cleanupStaleCache(context: Context) {
        cleanupSharedPosterFiles(File(context.cacheDir, SHARED_POSTER_DIR), keepLatest = 1)
    }

    /**
     * Builds an Android Sharesheet chooser Intent with ClipData thumbnail preview and temporary
     * URI read permission for any image-capable receiving app.
     */
    fun buildShareChooserIntent(uri: Uri, subject: String, chooserTitle: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = POSTER_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
