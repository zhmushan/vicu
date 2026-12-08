package com.zhmushan.vicu.feature.share

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * Exports rendered share poster PNG bytes either to Android's system share sheet via `FileProvider`
 * (`cacheDir/shares/` PNG files) or permanently into the user's Pictures gallery via `MediaStore`.
 */
object SharePosterExporter {
    private const val SHARES_SUBDIR = "shares"

    fun writeCachePng(
        context: Context,
        pngBytes: ByteArray,
        fileNamePrefix: String,
    ): File {
        val dir = File(context.cacheDir, SHARES_SUBDIR).apply { mkdirs() }
        val safeName = fileNamePrefix.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(dir, "$safeName.png")
        file.writeBytes(pngBytes)
        return file
    }

    fun clearCachedPosters(context: Context) {
        val dir = File(context.cacheDir, SHARES_SUBDIR)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }

    fun sharePng(
        context: Context,
        pngBytes: ByteArray,
        fileNamePrefix: String,
        shareTitle: String,
    ): Result<Unit> = runCatching {
        val file = writeCachePng(context, pngBytes, fileNamePrefix)
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, shareTitle)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, shareTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun savePngToGallery(
        context: Context,
        pngBytes: ByteArray,
        displayName: String,
    ): Result<Unit> = runCatching {
        val resolver = context.contentResolver
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$safeName.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Vicu")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create MediaStore image entry.")

        try {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(pngBytes)
                stream.flush()
            } ?: error("Could not open MediaStore output stream.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, publish, null, null)
            }
        } catch (err: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw err
        }
    }
}
