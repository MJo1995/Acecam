package com.acecam.app.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

class GalleryExporter(private val context: Context) {

    /**
     * Copies a private app recording bit-for-bit into public Movies/AceCam via MediaStore
     * so it immediately appears in the phone's Gallery without requiring legacy storage permissions.
     * Pre-checks playability and free storage, flushes the stream, and verifies exact copied byte count.
     */
    suspend fun exportToGallery(
        sourceFile: File,
        durationMs: Long = 1L,
        availableBytes: Long? = null
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val fileExists = sourceFile.exists()
            val expectedBytes = if (fileExists) sourceFile.length() else 0L
            val freeBytes = availableBytes ?: queryExternalAvailableBytes()

            val validationError = validateExportPreconditions(
                fileExists = fileExists,
                fileSizeBytes = expectedBytes,
                durationMs = durationMs,
                availableBytes = freeBytes
            )
            require(validationError == null) { validationError ?: "Invalid recording file" }

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.DATE_TAKEN, sourceFile.lastModified())
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/AceCam"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }

            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val destUri = resolver.insert(collection, values)
                ?: error("Failed to create MediaStore video entry")

            try {
                var copiedBytes = 0L
                resolver.openOutputStream(destUri)?.use { outStream ->
                    FileInputStream(sourceFile).use { inStream ->
                        copiedBytes = inStream.copyTo(outStream, bufferSize = 64 * 1024)
                    }
                    outStream.flush()
                } ?: error("Failed to open MediaStore output stream")

                if (!verifyExportIntegrity(expectedBytes, copiedBytes)) {
                    error("Export verification failed ($copiedBytes / $expectedBytes bytes copied)")
                }

                val doneValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(destUri, doneValues, null, null)
                destUri
            } catch (e: Exception) {
                runCatching { resolver.delete(destUri, null, null) }
                throw e
            }
        }
    }

    private fun queryExternalAvailableBytes(): Long {
        return try {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            val path = if (dir.exists()) dir.absolutePath else context.filesDir.absolutePath
            StatFs(path).availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    companion object {
        const val EXPORT_MIN_HEADROOM_BYTES: Long = 100L * 1024L * 1024L // 100 MB safety headroom

        /**
         * Validates preconditions before creating a MediaStore entry.
         * Returns null when valid, or a clear user-facing error message when invalid.
         */
        fun validateExportPreconditions(
            fileExists: Boolean,
            fileSizeBytes: Long,
            durationMs: Long,
            availableBytes: Long
        ): String? {
            if (!fileExists) {
                return "Recording file not found"
            }
            if (fileSizeBytes <= 0L) {
                return "Recording file is empty"
            }
            if (durationMs <= 0L) {
                return "Recording appears incomplete or unplayable"
            }
            val requiredBytes = fileSizeBytes + EXPORT_MIN_HEADROOM_BYTES
            if (availableBytes < requiredBytes) {
                return "Not enough free storage to export this video"
            }
            return null
        }

        /**
         * Confirms bit-exact export size equality for non-empty files.
         */
        fun verifyExportIntegrity(expectedBytes: Long, copiedBytes: Long): Boolean {
            return expectedBytes > 0L && copiedBytes == expectedBytes
        }
    }
}
