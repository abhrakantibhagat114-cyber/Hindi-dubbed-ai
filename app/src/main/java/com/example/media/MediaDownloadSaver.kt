package com.example.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream

object MediaDownloadSaver {

    suspend fun saveToDownloads(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        onProgress: (Int) -> Unit = {},
    ): Uri = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            throw IllegalStateException("File $displayName is missing or empty.")
        }

        val totalBytes = sourceFile.length().coerceAtLeast(1L)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/HindiDubAI",
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }

            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create Downloads entry for $displayName.")

            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    copyWithProgress(sourceFile, out, totalBytes, onProgress)
                } ?: throw IllegalStateException("Could not open Downloads output stream.")

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                onProgress(100)
                itemUri
            } catch (e: Exception) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw e
            }
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                "HindiDubAI",
            ).apply { if (!exists()) mkdirs() }
            val destFile = File(dir, displayName)
            destFile.outputStream().use { out ->
                copyWithProgress(sourceFile, out, totalBytes, onProgress)
            }
            onProgress(100)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
        }
    }

    fun uriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun cleanupExpiredTempFiles(context: Context, retentionHours: Int) {
        val cutoffMs = System.currentTimeMillis() - (retentionHours.coerceAtLeast(1) * 3_600_000L)
        val root = File(context.cacheDir, "hindidub_jobs")
        if (!root.exists()) return
        root.listFiles()?.forEach { child ->
            if (child.lastModified() < cutoffMs) {
                child.deleteRecursively()
            }
        }
    }

    private fun copyWithProgress(
        source: File,
        out: OutputStream,
        totalBytes: Long,
        onProgress: (Int) -> Unit,
    ) {
        val buf = ByteArray(64 * 1024)
        var copied = 0L
        FileInputStream(source).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
                copied += read
                val pct = ((copied.toDouble() / totalBytes) * 100.0).toInt().coerceIn(0, 99)
                onProgress(pct)
            }
        }
        out.flush()
    }
}
