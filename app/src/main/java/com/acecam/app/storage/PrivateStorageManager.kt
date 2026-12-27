package com.acecam.app.storage

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.StatFs
import android.util.LruCache
import com.acecam.app.camera.CameraLens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class RecordingItem(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val lastModifiedMs: Long,
    val isExportedToGallery: Boolean = false
)

class PrivateStorageManager(context: Context) {

    private data class VideoMeta(val durationMs: Long, val width: Int, val height: Int)
    private data class CachedVideoMeta(
        val lastModifiedMs: Long,
        val sizeBytes: Long,
        val meta: VideoMeta
    )

    private val metadataCache = ConcurrentHashMap<String, CachedVideoMeta>()
    private val thumbnailCache = object : LruCache<String, Bitmap>(THUMBNAIL_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.allocationByteCount.coerceAtLeast(1)
        }
    }

    val recordingsDir: File = File(context.filesDir, "recordings").apply {
        if (!exists()) mkdirs()
        val nomedia = File(this, ".nomedia")
        if (!nomedia.exists()) {
            try {
                nomedia.createNewFile()
            } catch (_: Exception) {
            }
        }
    }

    fun availableBytes(): Long {
        return try {
            val stat = StatFs(recordingsDir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    fun hasEnoughStorage(minBytes: Long = MIN_FREE_BYTES): Boolean {
        return availableBytes() >= minBytes
    }

    fun createSessionPrefix(lens: CameraLens, timestampMs: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val tag = if (lens == CameraLens.FRONT) "FRONT" else "BACK"
        return "ACE_${formatter.format(Date(timestampMs))}_$tag"
    }

    fun createSegmentFile(sessionPrefix: String, segmentIndex: Int): File {
        val name = buildSegmentFileName(sessionPrefix, segmentIndex)
        return File(recordingsDir, name)
    }

    suspend fun listRecordings(
        exportedNames: Set<String> = emptySet(),
        activeRecordingPath: String? = null
    ): List<RecordingItem> = withContext(Dispatchers.IO) {
        val files = recordingsDir.listFiles { file ->
            file.isFile &&
                file.extension.equals("mp4", ignoreCase = true) &&
                file.length() > 0L &&
                file.absolutePath != activeRecordingPath
        }?.sortedByDescending { it.lastModified() }.orEmpty()

        // Prune stale metadata entries for deleted recordings
        val activePaths = files.mapTo(HashSet(files.size)) { it.absolutePath }
        metadataCache.keys.retainAll(activePaths)

        files.map { file ->
            val path = file.absolutePath
            val sizeBytes = file.length()
            val lastMod = file.lastModified()
            val cached = metadataCache[path]
            val meta = if (cached != null && cached.lastModifiedMs == lastMod && cached.sizeBytes == sizeBytes) {
                cached.meta
            } else {
                extractMetadata(file).also { extracted ->
                    metadataCache[path] = CachedVideoMeta(
                        lastModifiedMs = lastMod,
                        sizeBytes = sizeBytes,
                        meta = extracted
                    )
                }
            }
            RecordingItem(
                file = file,
                name = file.name,
                sizeBytes = sizeBytes,
                durationMs = meta.durationMs,
                width = meta.width,
                height = meta.height,
                lastModifiedMs = lastMod,
                isExportedToGallery = exportedNames.contains(file.name)
            )
        }
    }

    suspend fun loadThumbnail(file: File): Bitmap? = withContext(Dispatchers.IO) {
        val key = file.absolutePath
        thumbnailCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        val decoded = try {
            retriever.setDataSource(key)
            retriever.getScaledFrameAtTime(
                500_000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                320,
                320
            )
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        if (decoded != null) {
            thumbnailCache.put(key, decoded)
        }
        decoded
    }

    fun deleteRecording(file: File): Boolean {
        val key = file.absolutePath
        val deleted = try {
            file.exists() && file.delete()
        } catch (_: Exception) {
            false
        }
        if (deleted) {
            metadataCache.remove(key)
            thumbnailCache.remove(key)
        }
        return deleted
    }

    private fun extractMetadata(file: File): VideoMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
            )?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
            )?.toIntOrNull() ?: 0
            VideoMeta(duration, width, height)
        } catch (_: Exception) {
            VideoMeta(0L, 0, 0)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        const val MIN_FREE_BYTES = 500L * 1024L * 1024L // 500 MB safety buffer
        internal const val THUMBNAIL_CACHE_BYTES = 8 * 1024 * 1024 // 8 MB thumbnail LRU cache

        fun buildSegmentFileName(sessionPrefix: String, segmentIndex: Int): String {
            return if (segmentIndex <= 1) {
                "$sessionPrefix.mp4"
            } else {
                "${sessionPrefix}_part${"%02d".format(Locale.US, segmentIndex)}.mp4"
            }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return "%.1f KB".format(Locale.US, kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return "%.1f MB".format(Locale.US, mb)
            val gb = mb / 1024.0
            return "%.2f GB".format(Locale.US, gb)
        }

        fun formatDurationMs(durationMs: Long): String {
            val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
            val h = totalSec / 3600
            val m = (totalSec % 3600) / 60
            val s = totalSec % 60
            return if (h > 0) {
                "%02d:%02d:%02d".format(Locale.US, h, m, s)
            } else {
                "%02d:%02d".format(Locale.US, m, s)
            }
        }
    }
}
