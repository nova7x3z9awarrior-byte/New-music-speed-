package com.example.music.data

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.resume

sealed class DeleteFileResult {
    data object Deleted : DeleteFileResult()
    data class RequiresUserConsent(val intentSender: IntentSender) : DeleteFileResult()
    data class Failed(val reason: String) : DeleteFileResult()
}

sealed class RenameFileResult {
    data class Success(val track: AudioTrackItem) : RenameFileResult()
    data class RequiresUserConsent(val intentSender: IntentSender) : RenameFileResult()
    data class Failed(val reason: String) : RenameFileResult()
}

data class IncrementalMediaScanResult(
    val added: List<AudioTrackItem>,
    val removedIds: Set<String>
)

class MediaLibraryScanner(private val context: Context) {

    private data class ExtractedMeta(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long,
        val hasVideo: Boolean = false
    )

    private val videoExtensions = setOf(
        "mp4", "m4v", "mkv", "avi", "mov", "wmv", "flv",
        "ts", "m2ts", "mts", "mpg", "mpeg", "ogv", "vob",
        "f4v", "divx", "asf", "rm", "rmvb", "3g2"
    )

    private val ambiguousExtensions = setOf(
        "3gp", "3gpp", "webm", "ogg"
    )

    private fun extractExtension(nameOrPath: String?): String =
        nameOrPath?.substringAfterLast('/')?.substringAfterLast('.', "")?.lowercase().orEmpty()

    private fun hasVideoTrack(uri: Uri): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            hasVideo.equals("yes", ignoreCase = true) || width > 0
        } catch (t: Throwable) {
            Log.w("MediaLibraryScanner", "Video track probe failed for $uri", t)
            false
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun isExcludedVideo(uri: Uri, mimeType: String?, displayName: String?, filePath: String? = null): Boolean {
        if (mimeType?.startsWith("video/", ignoreCase = true) == true) return true
        val nameExt = extractExtension(displayName)
        val pathExt = extractExtension(filePath)
        if (nameExt in videoExtensions || pathExt in videoExtensions) return true
        if (nameExt in ambiguousExtensions || pathExt in ambiguousExtensions || mimeType.equals("audio/webm", ignoreCase = true)) {
            if (hasVideoTrack(uri)) return true
        }
        return false
    }

    private val localFileMetaCache = LruCache<String, ExtractedMeta>(512)
    private val rejectedMediaStoreIds = HashSet<Long>()

    fun clearRejectedMediaStoreCache() {
        synchronized(rejectedMediaStoreIds) {
            rejectedMediaStoreIds.clear()
        }
    }

    private fun getCachedMeta(key: String): ExtractedMeta? = synchronized(localFileMetaCache) {
        localFileMetaCache.get(key)
    }

    private fun putCachedMeta(key: String, meta: ExtractedMeta) {
        synchronized(localFileMetaCache) {
            localFileMetaCache.put(key, meta)
        }
    }

    suspend fun scanDeviceMediaStore(
        minDurationMs: Long = 1000L,
        musicFilesOnly: Boolean = false
    ): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<AudioTrackItem>()
        val seenPathsOrNames = HashSet<String>()
        val minMs = minDurationMs.coerceAtLeast(500L)

        val collections = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL))
            }
            add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        }.distinct()

        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
        }

        // Allow NULL/0 durations so freshly downloaded or unindexed audio files aren't dropped silently.
        val selectionBuilder = StringBuilder()
        selectionBuilder.append("(${MediaStore.Audio.Media.DURATION} >= ? OR ${MediaStore.Audio.Media.DURATION} IS NULL OR ${MediaStore.Audio.Media.DURATION} = 0)")
        selectionBuilder.append(" AND (${MediaStore.Audio.Media.IS_RINGTONE} = 0 OR ${MediaStore.Audio.Media.IS_RINGTONE} IS NULL)")
        selectionBuilder.append(" AND (${MediaStore.Audio.Media.IS_ALARM} = 0 OR ${MediaStore.Audio.Media.IS_ALARM} IS NULL)")
        selectionBuilder.append(" AND (${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 OR ${MediaStore.Audio.Media.IS_NOTIFICATION} IS NULL)")
        selectionBuilder.append(" AND (${MediaStore.Audio.Media.MIME_TYPE} IS NULL OR ${MediaStore.Audio.Media.MIME_TYPE} NOT LIKE 'video/%')")
        if (musicFilesOnly) {
            selectionBuilder.append(" AND ${MediaStore.Audio.Media.IS_MUSIC} != 0")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selectionBuilder.append(" AND (${MediaStore.MediaColumns.IS_PENDING} = 0 OR ${MediaStore.MediaColumns.IS_PENDING} IS NULL)")
        }

        val selectionArgs = arrayOf(minMs.toString())
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        val seenIds = HashSet<Long>()

        for (collection in collections) {
            try {
                context.contentResolver.query(
                    collection,
                    projectionList.toTypedArray(),
                    selectionBuilder.toString(),
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    @Suppress("DEPRECATION")
                    val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                    val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                    } else -1
                    val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                    } else -1

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        if (!seenIds.add(id)) continue
                        val filePath = if (dataCol >= 0) cursor.getString(dataCol) else null
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        val displayName = cursor.getString(nameCol)
                        val rawTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                            ?: displayName?.substringBeforeLast('.')
                            ?: "Audio $id"
                        val artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "Unknown Artist"
                        val rawAlbum = cursor.getString(albumCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        val album = rawAlbum ?: "Unknown Album"
                        val sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                        val mime = cursor.getString(mimeCol) ?: "audio/*"
                        if (isExcludedVideo(contentUri, mime, displayName, filePath)) continue
                        if (filePath != null) {
                            seenPathsOrNames.add(filePath.lowercase())
                        } else if (!displayName.isNullOrBlank()) {
                            seenPathsOrNames.add("${displayName.lowercase()}:$sizeBytes")
                        }

                        var isAppExported = false
                        val folder: String
                        val folderPath: String
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                            val rel = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                            if (bucket.equals("Music Speed", ignoreCase = true) ||
                                (rel?.contains("Music Speed", ignoreCase = true) == true)
                            ) {
                                isAppExported = true
                            }
                            folder = bucket?.takeIf { it.isNotBlank() }
                                ?: rel?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                                ?: filePath?.let { File(it).parentFile?.name }?.takeIf { it.isNotBlank() }
                                ?: "Music"
                            folderPath = rel?.trim('/')?.takeIf { it.isNotBlank() }
                                ?: filePath?.let { File(it).parentFile?.absolutePath }?.takeIf { it.isNotBlank() }
                                ?: folder
                        } else {
                            val parentFile = filePath?.let { File(it).parentFile }
                            val parentName = parentFile?.name
                            if (parentName.equals("Music Speed", ignoreCase = true)) {
                                isAppExported = true
                            }
                            folder = parentName?.takeIf { it.isNotBlank() } ?: "Music"
                            folderPath = parentFile?.absolutePath?.takeIf { it.isNotBlank() } ?: folder
                        }

                        val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L

                        result.add(
                            AudioTrackItem(
                                id = "ms_$id",
                                title = rawTitle,
                                artist = artist,
                                album = album,
                                folderName = folder,
                                uri = contentUri.toString(),
                                durationMs = cursor.getLong(durCol).coerceAtLeast(0L),
                                dateAddedSec = dateAdded,
                                isImported = false,
                                isExported = isAppExported,
                                albumArtUri = null,
                                mimeType = mime,
                                sizeBytes = sizeBytes,
                                folderPath = folderPath
                            )
                        )
                    }
                }
                if (result.isNotEmpty()) break
            } catch (sec: SecurityException) {
                Log.w("MediaLibraryScanner", "MediaStore query denied for $collection", sec)
            } catch (t: Throwable) {
                Log.w("MediaLibraryScanner", "MediaStore query failed for $collection", t)
            }
        }

        // If All Files Access is granted, supplement with direct filesystem scan so songs are
        // still discovered when MediaStore isn't indexed yet or READ_MEDIA_AUDIO wasn't granted.
        val hasAllFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        if (hasAllFiles) {
            val fsTracks = scanExternalStorageAudio(seenPathsOrNames, minMs)
            if (fsTracks.isNotEmpty()) {
                result.addAll(fsTracks)
            }
        }

        result
    }

    /**
     * Ultra-lightweight incremental sync for MediaStore content changes.
     * Queries only `_ID` first (zero metadata decoding, zero directory traversal),
     * then fetches full row metadata exclusively for brand-new IDs.
     */
    suspend fun scanNewMediaStoreTracksSince(
        knownMediaStoreIds: Set<Long>,
        minDurationMs: Long = 1000L,
        musicFilesOnly: Boolean = false
    ): IncrementalMediaScanResult = withContext(Dispatchers.IO) {
        val minMs = minDurationMs.coerceAtLeast(500L)
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val baseSelection = buildString {
            append("(${MediaStore.Audio.Media.DURATION} >= ? OR ${MediaStore.Audio.Media.DURATION} IS NULL OR ${MediaStore.Audio.Media.DURATION} = 0)")
            append(" AND (${MediaStore.Audio.Media.IS_RINGTONE} = 0 OR ${MediaStore.Audio.Media.IS_RINGTONE} IS NULL)")
            append(" AND (${MediaStore.Audio.Media.IS_ALARM} = 0 OR ${MediaStore.Audio.Media.IS_ALARM} IS NULL)")
            append(" AND (${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 OR ${MediaStore.Audio.Media.IS_NOTIFICATION} IS NULL)")
            append(" AND (${MediaStore.Audio.Media.MIME_TYPE} IS NULL OR ${MediaStore.Audio.Media.MIME_TYPE} NOT LIKE 'video/%')")
            if (musicFilesOnly) {
                append(" AND ${MediaStore.Audio.Media.IS_MUSIC} != 0")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                append(" AND (${MediaStore.MediaColumns.IS_PENDING} = 0 OR ${MediaStore.MediaColumns.IS_PENDING} IS NULL)")
            }
        }
        val baseArgs = arrayOf(minMs.toString())

        val currentIds = HashSet<Long>()
        val idQuerySucceeded = try {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Audio.Media._ID),
                baseSelection,
                baseArgs,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                while (cursor.moveToNext()) {
                    currentIds.add(cursor.getLong(idCol))
                }
                true
            } ?: false
        } catch (t: Throwable) {
            Log.w("MediaLibraryScanner", "Incremental MediaStore ID query failed", t)
            false
        }

        if (!idQuerySucceeded) {
            return@withContext IncrementalMediaScanResult(emptyList(), emptySet())
        }

        val candidateNewIds = synchronized(rejectedMediaStoreIds) {
            rejectedMediaStoreIds.retainAll(currentIds)
            currentIds.filter { it !in knownMediaStoreIds && it !in rejectedMediaStoreIds }
        }
        val removedTrackIds = knownMediaStoreIds
            .filter { it !in currentIds }
            .mapTo(HashSet()) { "ms_$it" }

        if (candidateNewIds.isEmpty()) {
            return@withContext IncrementalMediaScanResult(emptyList(), removedTrackIds)
        }

        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
        }

        val added = mutableListOf<AudioTrackItem>()
        for (chunk in candidateNewIds.chunked(100)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val selection = "${MediaStore.Audio.Media._ID} IN ($placeholders)"
            val args = chunk.map { it.toString() }.toTypedArray()
            try {
                context.contentResolver.query(
                    collection,
                    projectionList.toTypedArray(),
                    selection,
                    args,
                    "${MediaStore.Audio.Media.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    @Suppress("DEPRECATION")
                    val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                    val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                    } else -1
                    val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                    } else -1

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val filePath = if (dataCol >= 0) cursor.getString(dataCol) else null
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        val displayName = cursor.getString(nameCol)
                        val mime = cursor.getString(mimeCol) ?: "audio/*"
                        if (isExcludedVideo(contentUri, mime, displayName, filePath)) {
                            synchronized(rejectedMediaStoreIds) {
                                rejectedMediaStoreIds.add(id)
                            }
                            continue
                        }
                        val rawTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                            ?: displayName?.substringBeforeLast('.')
                            ?: "Audio $id"
                        val artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "Unknown Artist"
                        val rawAlbum = cursor.getString(albumCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "Unknown Album"
                        val sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                        var isAppExported = false
                        val folder: String
                        val folderPath: String
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                            val rel = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                            if (bucket.equals("Music Speed", ignoreCase = true) ||
                                (rel?.contains("Music Speed", ignoreCase = true) == true)
                            ) {
                                isAppExported = true
                            }
                            folder = bucket?.takeIf { it.isNotBlank() }
                                ?: rel?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                                ?: filePath?.let { File(it).parentFile?.name }?.takeIf { it.isNotBlank() }
                                ?: "Music"
                            folderPath = rel?.trim('/')?.takeIf { it.isNotBlank() }
                                ?: filePath?.let { File(it).parentFile?.absolutePath }?.takeIf { it.isNotBlank() }
                                ?: folder
                        } else {
                            val parentFile = filePath?.let { File(it).parentFile }
                            val parentName = parentFile?.name
                            if (parentName.equals("Music Speed", ignoreCase = true)) {
                                isAppExported = true
                            }
                            folder = parentName?.takeIf { it.isNotBlank() } ?: "Music"
                            folderPath = parentFile?.absolutePath?.takeIf { it.isNotBlank() } ?: folder
                        }
                        val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                        added.add(
                            AudioTrackItem(
                                id = "ms_$id",
                                title = rawTitle,
                                artist = artist,
                                album = rawAlbum,
                                folderName = folder,
                                uri = contentUri.toString(),
                                durationMs = cursor.getLong(durCol).coerceAtLeast(0L),
                                dateAddedSec = dateAdded,
                                isImported = false,
                                isExported = isAppExported,
                                albumArtUri = null,
                                mimeType = mime,
                                sizeBytes = sizeBytes,
                                folderPath = folderPath
                            )
                        )
                    }
                }
            } catch (_: Throwable) {
            }
        }

        IncrementalMediaScanResult(added = added, removedIds = removedTrackIds)
    }

    /**
     * Re-queries MediaStore rows for existing tracks that were previously observed with
     * incomplete duration or byte size (for example, right as a download finished).
     */
    suspend fun refreshIncompleteMediaStoreTracks(
        incompleteIds: List<Long>
    ): Map<String, AudioTrackItem> = withContext(Dispatchers.IO) {
        if (incompleteIds.isEmpty()) return@withContext emptyMap()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
        }
        val updated = HashMap<String, AudioTrackItem>(incompleteIds.size)
        for (chunk in incompleteIds.chunked(100)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val selection = buildString {
                append("${MediaStore.Audio.Media._ID} IN ($placeholders)")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    append(" AND (${MediaStore.MediaColumns.IS_PENDING} = 0 OR ${MediaStore.MediaColumns.IS_PENDING} IS NULL)")
                }
            }
            val args = chunk.map { it.toString() }.toTypedArray()
            try {
                context.contentResolver.query(
                    collection,
                    projectionList.toTypedArray(),
                    selection,
                    args,
                    null
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    @Suppress("DEPRECATION")
                    val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                    val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                    } else -1
                    val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                    } else -1

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val filePath = if (dataCol >= 0) cursor.getString(dataCol) else null
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        val displayName = cursor.getString(nameCol)
                        val mime = cursor.getString(mimeCol) ?: "audio/*"
                        if (isExcludedVideo(contentUri, mime, displayName, filePath)) continue
                        val rawTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                            ?: displayName?.substringBeforeLast('.')
                            ?: "Audio $id"
                        val artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "Unknown Artist"
                        val rawAlbum = cursor.getString(albumCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "Unknown Album"
                        val sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                        var isAppExported = false
                        val folder: String
                        val folderPath: String
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                            val rel = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                            if (bucket.equals("Music Speed", ignoreCase = true) ||
                                (rel?.contains("Music Speed", ignoreCase = true) == true)
                            ) {
                                isAppExported = true
                            }
                            folder = bucket?.takeIf { it.isNotBlank() }
                                ?: rel?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                                ?: filePath?.let { File(it).parentFile?.name }?.takeIf { it.isNotBlank() }
                                ?: "Music"
                            folderPath = rel?.trim('/')?.takeIf { it.isNotBlank() }
                                ?: filePath?.let { File(it).parentFile?.absolutePath }?.takeIf { it.isNotBlank() }
                                ?: folder
                        } else {
                            val parentFile = filePath?.let { File(it).parentFile }
                            val parentName = parentFile?.name
                            if (parentName.equals("Music Speed", ignoreCase = true)) {
                                isAppExported = true
                            }
                            folder = parentName?.takeIf { it.isNotBlank() } ?: "Music"
                            folderPath = parentFile?.absolutePath?.takeIf { it.isNotBlank() } ?: folder
                        }
                        val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                        val itemId = "ms_$id"
                        updated[itemId] = AudioTrackItem(
                            id = itemId,
                            title = rawTitle,
                            artist = artist,
                            album = rawAlbum,
                            folderName = folder,
                            uri = contentUri.toString(),
                            durationMs = cursor.getLong(durCol).coerceAtLeast(0L),
                            dateAddedSec = dateAdded,
                            isImported = false,
                            isExported = isAppExported,
                            albumArtUri = null,
                            mimeType = mime,
                            sizeBytes = sizeBytes,
                            folderPath = folderPath
                        )
                    }
                }
            } catch (_: Throwable) {
            }
        }
        updated
    }

    /**
     * When All Files Access is granted, scans external storage for audio files that have not yet
     * been indexed by MediaStore (for example, files downloaded or copied by external file managers)
     * and requests MediaScanner indexing for them.
     */
    suspend fun scanNewExternalStorageAudioSince(
        knownTracks: List<AudioTrackItem>,
        minDurationMs: Long = 1000L
    ): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        val hasAllFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        if (!hasAllFiles) return@withContext emptyList()

        val seenPathsOrNames = HashSet<String>(knownTracks.size * 2 + 64)
        for (track in knownTracks) {
            val uri = Uri.parse(track.uri)
            if (uri.scheme == "file") {
                uri.path?.lowercase()?.let { seenPathsOrNames.add(it) }
                uri.lastPathSegment?.lowercase()?.let { seg ->
                    if (track.sizeBytes > 0L) {
                        seenPathsOrNames.add("$seg:${track.sizeBytes}")
                    }
                }
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        try {
            context.contentResolver.query(
                collection,
                arrayOf(
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.SIZE,
                    @Suppress("DEPRECATION")
                    MediaStore.Audio.Media.DATA
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                while (cursor.moveToNext()) {
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    if (!path.isNullOrBlank()) {
                        seenPathsOrNames.add(path.lowercase())
                    }
                    if (!displayName.isNullOrBlank() && size > 0L) {
                        seenPathsOrNames.add("${displayName.lowercase()}:$size")
                    }
                }
            }
        } catch (_: Throwable) {
        }

        val minMs = minDurationMs.coerceAtLeast(500L)
        val newFsTracks = scanExternalStorageAudio(seenPathsOrNames, minMs)
        if (newFsTracks.isNotEmpty()) {
            val newPaths = newFsTracks.mapNotNull { Uri.parse(it.uri).path }.toTypedArray()
            if (newPaths.isNotEmpty()) {
                runCatching { MediaScannerConnection.scanFile(context, newPaths, null, null) }
            }
        }
        newFsTracks
    }

    private fun scanExternalStorageAudio(
        seenPathsOrNames: MutableSet<String>,
        minDurationMs: Long
    ): List<AudioTrackItem> {
        val root = try {
            Environment.getExternalStorageDirectory()
        } catch (_: Throwable) {
            return emptyList()
        }
        if (root == null || !root.exists() || !root.canRead()) return emptyList()

        val audioExtensions = setOf(
            "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma", "amr", "3gp", "webm"
        )
        val skippedDirNames = setOf(
            "ringtones", "notifications", "alarms", "cache", "thumbnails"
        )
        val found = mutableListOf<AudioTrackItem>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        val maxDepth = 6
        val maxFiles = 2000

        while (queue.isNotEmpty() && found.size < maxFiles) {
            val (dir, depth) = queue.removeFirst()
            val children = try {
                dir.listFiles()
            } catch (_: Throwable) {
                null
            } ?: continue

            for (child in children) {
                if (found.size >= maxFiles) break
                val name = child.name
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    if (depth >= maxDepth) continue
                    val lower = name.lowercase()
                    if (lower in skippedDirNames) continue
                    if (depth == 0 && lower == "android") continue
                    queue.add(child to (depth + 1))
                } else if (child.isFile && child.length() > 8_192L) {
                    val ext = child.extension.lowercase()
                    if (ext !in audioExtensions || ext in videoExtensions) continue
                    val lowerPath = child.absolutePath.lowercase()
                    val nameKey = "${name.lowercase()}:${child.length()}"
                    if (lowerPath in seenPathsOrNames || nameKey in seenPathsOrNames) continue
                    seenPathsOrNames.add(lowerPath)
                    seenPathsOrNames.add(nameKey)

                    val uri = Uri.fromFile(child)
                    val cacheKey = "${child.absolutePath}_${child.lastModified()}_${child.length()}"
                    val meta = getCachedMeta(cacheKey)
                        ?: extractMetadata(uri).also { extracted ->
                            if (extracted.durationMs > 0L) {
                                putCachedMeta(cacheKey, extracted)
                            }
                        }
                    if (meta.hasVideo) continue
                    if (meta.durationMs in 1 until minDurationMs) continue
                    val mime = when (ext) {
                        "mp3" -> "audio/mpeg"
                        "m4a", "aac" -> "audio/mp4"
                        "wav" -> "audio/wav"
                        "flac" -> "audio/flac"
                        "ogg", "opus" -> "audio/ogg"
                        "amr" -> "audio/amr"
                        "webm" -> "audio/webm"
                        else -> "audio/*"
                    }
                    val folderName = child.parentFile?.name?.takeIf { it.isNotBlank() } ?: "Music"
                    val parentAbsPath = child.parentFile?.absolutePath?.takeIf { it.isNotBlank() } ?: folderName
                    found.add(
                        AudioTrackItem(
                            id = stableUriId(uri),
                            title = meta.title?.takeIf { it.isNotBlank() } ?: child.nameWithoutExtension,
                            artist = meta.artist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist",
                            album = meta.album?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Album",
                            folderName = folderName,
                            uri = uri.toString(),
                            durationMs = meta.durationMs,
                            dateAddedSec = child.lastModified() / 1000L,
                            isImported = false,
                            isExported = folderName.equals("Music Speed", ignoreCase = true),
                            albumArtUri = null,
                            mimeType = mime,
                            sizeBytes = child.length(),
                            folderPath = parentAbsPath
                        )
                    )
                }
            }
        }
        return found
    }

    suspend fun scanAppExports(): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        scanInternalDir(
            dirName = "Exports",
            idPrefix = "exp_",
            artistLabel = "Music Speed Export",
            albumLabel = "Exports",
            folderLabel = "Music Speed",
            isExported = true
        )
    }

    private fun scanInternalDir(
        dirName: String,
        idPrefix: String,
        artistLabel: String,
        albumLabel: String,
        folderLabel: String,
        isExported: Boolean
    ): List<AudioTrackItem> {
        val dir = File(context.filesDir, dirName)
        if (!dir.exists()) return emptyList()
        val files = dir.listFiles()?.filter { it.isFile && it.length() > 0L }
            ?.sortedByDescending { it.lastModified() }
            ?: return emptyList()

        return files.map { file ->
            val uri = Uri.fromFile(file)
            val cacheKey = "${file.absolutePath}_${file.lastModified()}_${file.length()}"
            val meta = getCachedMeta(cacheKey)?.takeIf { it.durationMs > 0L }
                ?: extractMetadata(uri).also { extracted ->
                    if (extracted.durationMs > 0L) {
                        putCachedMeta(cacheKey, extracted)
                    }
                }
            val ext = file.extension.lowercase()
            val mime = when (ext) {
                "wav" -> "audio/wav"
                "flac" -> "audio/flac"
                else -> "audio/mp4"
            }
            AudioTrackItem(
                id = "$idPrefix${file.name}",
                title = meta.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                artist = meta.artist?.takeIf { it.isNotBlank() } ?: artistLabel,
                album = meta.album?.takeIf { it.isNotBlank() } ?: albumLabel,
                folderName = folderLabel,
                uri = uri.toString(),
                durationMs = meta.durationMs,
                dateAddedSec = file.lastModified() / 1000L,
                isImported = false,
                isExported = isExported,
                albumArtUri = null,
                mimeType = mime,
                sizeBytes = file.length(),
                folderPath = "app://exports/$dirName"
            )
        }
    }

    suspend fun filterValidImportedTracks(tracks: List<AudioTrackItem>): List<AudioTrackItem> =
        withContext(Dispatchers.IO) {
            tracks.filter { item ->
                val uri = try {
                    Uri.parse(item.uri)
                } catch (_: Throwable) {
                    return@filter false
                }
                if (uri.scheme == "file" && uri.path != null) {
                    File(uri.path!!).exists()
                } else {
                    try {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
                    } catch (_: Throwable) {
                        false
                    }
                }
            }
        }

    suspend fun renameLocalFile(track: AudioTrackItem, rawNewName: String): AudioTrackItem? =
        (renameLocalFileDetailed(track, rawNewName) as? RenameFileResult.Success)?.track

    suspend fun renameLocalFileDetailed(
        track: AudioTrackItem,
        rawNewName: String,
        allowConsentPrompt: Boolean = true
    ): RenameFileResult = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
            ?: return@withContext RenameFileResult.Failed("Invalid file URI")
        val sanitized = sanitizeTrackFileName(rawNewName)
            ?: return@withContext RenameFileResult.Failed("Invalid file name")

        if (uri.scheme == "content") {
            val resolver = context.contentResolver
            val isMediaStoreUri = uri.authority == MediaStore.AUTHORITY ||
                track.uri.startsWith("content://media/")
            if (isMediaStoreUri) {
                val existingName = runCatching {
                    resolver.query(
                        uri,
                        arrayOf(MediaStore.Audio.Media.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull()
                val extFromName = existingName?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() }
                val ext = extFromName ?: when {
                    track.mimeType.contains("wav", ignoreCase = true) -> "wav"
                    track.mimeType.contains("flac", ignoreCase = true) -> "flac"
                    track.mimeType.contains("mpeg", ignoreCase = true) -> "mp3"
                    track.mimeType.contains("ogg", ignoreCase = true) -> "ogg"
                    else -> "m4a"
                }
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "$sanitized.$ext")
                    put(MediaStore.Audio.Media.TITLE, sanitized)
                }
                try {
                    val updatedRows = resolver.update(uri, values, null, null)
                    if (updatedRows > 0) {
                        return@withContext RenameFileResult.Success(track.copy(title = sanitized))
                    }
                } catch (sec: SecurityException) {
                    if (allowConsentPrompt) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            return@withContext try {
                                val pending = MediaStore.createWriteRequest(resolver, listOf(uri))
                                RenameFileResult.RequiresUserConsent(pending.intentSender)
                            } catch (_: Throwable) {
                                RenameFileResult.Failed("Permission required to rename audio file")
                            }
                        } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                            return@withContext RenameFileResult.RequiresUserConsent(
                                sec.userAction.actionIntent.intentSender
                            )
                        }
                    }
                    Log.w("MediaLibraryScanner", "Rename denied by scoped storage for ${track.uri}", sec)
                } catch (t: Throwable) {
                    Log.w("MediaLibraryScanner", "Rename failed for ${track.uri}", t)
                }

                // Direct file fallback when All Files Access or direct path write is available
                @Suppress("DEPRECATION")
                val filePath = runCatching {
                    resolver.query(
                        uri,
                        arrayOf(MediaStore.Audio.Media.DATA),
                        null,
                        null,
                        null
                    )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull()
                val srcFile = filePath?.let { File(it) }
                if (srcFile != null && srcFile.exists() && srcFile.parentFile != null) {
                    val fileExt = srcFile.extension.ifBlank { ext }
                    val dstFile = File(srcFile.parentFile!!, "$sanitized.$fileExt")
                    if (dstFile.absolutePath == srcFile.absolutePath) {
                        return@withContext RenameFileResult.Success(track.copy(title = sanitized))
                    }
                    if (!dstFile.exists() && runCatching { srcFile.renameTo(dstFile) }.getOrDefault(false)) {
                        val scannedUri = scanAndGetMediaUri(srcFile.absolutePath, dstFile.absolutePath)
                        val updatedTrack = if (scannedUri != null) {
                            val newMediaId = runCatching { ContentUris.parseId(scannedUri) }.getOrNull()
                            track.copy(
                                id = if (newMediaId != null && newMediaId > 0L) "ms_$newMediaId" else track.id,
                                title = sanitized,
                                uri = scannedUri.toString(),
                                dateAddedSec = dstFile.lastModified() / 1000L
                            )
                        } else {
                            track.copy(
                                id = stableUriId(Uri.fromFile(dstFile)),
                                title = sanitized,
                                uri = Uri.fromFile(dstFile).toString(),
                                dateAddedSec = dstFile.lastModified() / 1000L
                            )
                        }
                        return@withContext RenameFileResult.Success(updatedTrack)
                    }
                }

                if (allowConsentPrompt && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return@withContext try {
                        val pending = MediaStore.createWriteRequest(resolver, listOf(uri))
                        RenameFileResult.RequiresUserConsent(pending.intentSender)
                    } catch (_: Throwable) {
                        RenameFileResult.Failed("Could not rename file")
                    }
                }
                return@withContext RenameFileResult.Failed("Could not rename file")
            }

            // Non-MediaStore document / SAF URI
            return@withContext try {
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    val existingName = runCatching {
                        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull()
                    val ext = existingName?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() }
                    val targetDisplayName = if (ext != null) "$sanitized.$ext" else sanitized
                    val renamedUri = DocumentsContract.renameDocument(resolver, uri, targetDisplayName)
                    if (renamedUri != null) {
                        RenameFileResult.Success(
                            track.copy(
                                id = stableUriId(renamedUri),
                                title = sanitized,
                                uri = renamedUri.toString()
                            )
                        )
                    } else {
                        RenameFileResult.Failed("Could not rename document")
                    }
                } else {
                    RenameFileResult.Failed("Cannot rename this file")
                }
            } catch (_: Throwable) {
                RenameFileResult.Failed("Could not rename file")
            }
        }

        if (uri.scheme != "file" || uri.path == null) {
            return@withContext RenameFileResult.Failed("Unsupported file URI")
        }
        val currentFile = File(uri.path!!)
        if (!currentFile.exists()) return@withContext RenameFileResult.Failed("File not found")

        val ext = currentFile.extension.ifBlank { "m4a" }
        val parent = currentFile.parentFile ?: return@withContext RenameFileResult.Failed("Invalid folder")
        val parentCanonical = try {
            parent.canonicalPath
        } catch (_: Throwable) {
            return@withContext RenameFileResult.Failed("Invalid folder")
        }
        var targetFile = File(parent, "$sanitized.$ext")
        val initialCanonical = try {
            targetFile.canonicalPath
        } catch (_: Throwable) {
            return@withContext RenameFileResult.Failed("Invalid file name")
        }
        if (!initialCanonical.startsWith(parentCanonical + File.separator)) {
            return@withContext RenameFileResult.Failed("Invalid file name")
        }
        if (initialCanonical == currentFile.canonicalPath) return@withContext RenameFileResult.Success(track)
        if (targetFile.exists()) {
            targetFile = File(parent, "${sanitized}_${System.currentTimeMillis() % 10000}.$ext")
            val collisionCanonical = try {
                targetFile.canonicalPath
            } catch (_: Throwable) {
                return@withContext RenameFileResult.Failed("Invalid file name")
            }
            if (!collisionCanonical.startsWith(parentCanonical + File.separator)) {
                return@withContext RenameFileResult.Failed("Invalid file name")
            }
        }

        if (!currentFile.renameTo(targetFile)) return@withContext RenameFileResult.Failed("Could not rename file")
        val newUri = Uri.fromFile(targetFile)
        RenameFileResult.Success(
            track.copy(
                id = if (track.isExported) "exp_${targetFile.name}" else stableUriId(newUri),
                title = targetFile.nameWithoutExtension,
                uri = newUri.toString(),
                dateAddedSec = targetFile.lastModified() / 1000L
            )
        )
    }

    private suspend fun scanAndGetMediaUri(oldPath: String, newPath: String): Uri? {
        return withTimeoutOrNull(3500L) {
            suspendCancellableCoroutine { cont ->
                var resolved = false
                val remaining = java.util.concurrent.atomic.AtomicInteger(2)
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(oldPath, newPath),
                    null
                ) { path, scannedUri ->
                    if (!resolved && path == newPath && scannedUri != null) {
                        resolved = true
                        if (cont.isActive) cont.resume(scannedUri)
                    } else if (remaining.decrementAndGet() <= 0 && !resolved) {
                        resolved = true
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
    }

    suspend fun deleteTrackFile(track: AudioTrackItem): DeleteFileResult = withContext(Dispatchers.IO) {
        val uri = try {
            Uri.parse(track.uri)
        } catch (_: Throwable) {
            return@withContext DeleteFileResult.Failed("Invalid file URI")
        }

        if (uri.scheme == "file" && uri.path != null) {
            val file = File(uri.path!!)
            val allowedRoots = buildList {
                add(context.filesDir)
                add(context.cacheDir)
                context.getExternalFilesDir(null)?.let { add(it) }
                context.externalCacheDir?.let { add(it) }
            }
            if (!isSafeAppManagedFile(file, allowedRoots)) {
                return@withContext DeleteFileResult.Failed("Cannot delete file outside app storage")
            }
            return@withContext try {
                if (!file.exists()) {
                    DeleteFileResult.Failed("File not found")
                } else if (file.delete()) {
                    DeleteFileResult.Deleted
                } else {
                    DeleteFileResult.Failed("Could not delete file")
                }
            } catch (_: Throwable) {
                DeleteFileResult.Failed("Could not delete file")
            }
        }

        if (uri.scheme == "content") {
            val resolver = context.contentResolver
            val isMediaStoreUri = uri.authority == MediaStore.AUTHORITY ||
                track.uri.startsWith("content://media/")

            if (isMediaStoreUri) {
                try {
                    val deletedRows = resolver.delete(uri, null, null)
                    if (deletedRows > 0) {
                        return@withContext DeleteFileResult.Deleted
                    }
                } catch (sec: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        return@withContext try {
                            val pending = MediaStore.createDeleteRequest(resolver, listOf(uri))
                            DeleteFileResult.RequiresUserConsent(pending.intentSender)
                        } catch (_: Throwable) {
                            DeleteFileResult.Failed("Permission required to delete audio file")
                        }
                    } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                        return@withContext DeleteFileResult.RequiresUserConsent(
                            sec.userAction.actionIntent.intentSender
                        )
                    } else {
                        return@withContext DeleteFileResult.Failed("Permission denied while deleting file")
                    }
                } catch (_: Throwable) {
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return@withContext try {
                        val pending = MediaStore.createDeleteRequest(resolver, listOf(uri))
                        DeleteFileResult.RequiresUserConsent(pending.intentSender)
                    } catch (_: Throwable) {
                        DeleteFileResult.Failed("Could not delete file from device")
                    }
                }
                return@withContext DeleteFileResult.Failed("Could not delete file")
            }

            // Document / SAF URI
            return@withContext try {
                if (DocumentsContract.isDocumentUri(context, uri) &&
                    DocumentsContract.deleteDocument(resolver, uri)
                ) {
                    DeleteFileResult.Deleted
                } else {
                    DeleteFileResult.Failed("File provider did not allow deletion")
                }
            } catch (_: Throwable) {
                DeleteFileResult.Failed("Could not delete selected file")
            }
        }

        DeleteFileResult.Failed("Unsupported file location")
    }

    suspend fun extractAudioTrackFromUri(uri: Uri, folderLabel: String = "Imported"): AudioTrackItem? =
        withContext(Dispatchers.IO) {
            var displayName: String? = null
            var sizeBytes = 0L
            val mimeType = context.contentResolver.getType(uri) ?: "audio/*"

            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                        if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            } catch (_: Throwable) {
            }

            if (mimeType.startsWith("video/", ignoreCase = true) || extractExtension(displayName) in videoExtensions) {
                return@withContext null
            }

            val meta = extractMetadata(uri)
            if (meta.hasVideo) return@withContext null
            val cleanTitle = meta.title?.takeIf { it.isNotBlank() }
                ?: displayName?.substringBeforeLast('.')
                ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                ?: "Audio Track"

            AudioTrackItem(
                id = stableUriId(uri),
                title = cleanTitle,
                artist = meta.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
                album = meta.album?.takeIf { it.isNotBlank() } ?: folderLabel,
                folderName = folderLabel,
                uri = uri.toString(),
                durationMs = meta.durationMs,
                dateAddedSec = System.currentTimeMillis() / 1000L,
                isImported = true,
                isExported = false,
                albumArtUri = null,
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                folderPath = "imported://$folderLabel"
            )
        }

    suspend fun scanSafFolderTree(treeUri: Uri): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        data class CandidateFile(
            val docUri: Uri,
            val folderName: String,
            val folderPath: String,
            val fileName: String,
            val mimeType: String,
            val sizeBytes: Long
        )

        val candidates = mutableListOf<CandidateFile>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootFolderName = rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Music Folder" }
        val rootFolderPath = rootDocId.substringAfterLast(':').trim('/').ifBlank { rootFolderName }

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        data class FolderNode(val docId: String, val folderName: String, val folderPath: String, val depth: Int)
        val queue = ArrayDeque<FolderNode>()
        queue.add(FolderNode(rootDocId, rootFolderName, rootFolderPath, 0))

        val maxDepth = 5
        val maxAudioFiles = 2000

        while (queue.isNotEmpty() && candidates.size < maxAudioFiles) {
            val node = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, node.docId)
            try {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext() && candidates.size < maxAudioFiles) {
                        val childId = cursor.getString(idCol)
                        val mime = cursor.getString(mimeCol) ?: ""
                        val name = cursor.getString(nameCol) ?: ""

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (node.depth < maxDepth) {
                                val nextName = name.ifBlank { node.folderName }
                                val nextPath = "${node.folderPath}/$nextName"
                                queue.add(
                                    FolderNode(
                                        docId = childId,
                                        folderName = nextName,
                                        folderPath = nextPath,
                                        depth = node.depth + 1
                                    )
                                )
                            }
                            continue
                        }

                        val nameExt = extractExtension(name)
                        val isAudio = !mime.startsWith("video/", ignoreCase = true) &&
                            nameExt !in videoExtensions && (
                                mime.startsWith("audio/") ||
                                name.endsWith(".mp3", true) ||
                                name.endsWith(".wav", true) ||
                                name.endsWith(".m4a", true) ||
                                name.endsWith(".flac", true) ||
                                name.endsWith(".ogg", true) ||
                                name.endsWith(".aac", true)
                            )

                        if (isAudio) {
                            candidates.add(
                                CandidateFile(
                                    docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId),
                                    folderName = node.folderName,
                                    folderPath = node.folderPath,
                                    fileName = name,
                                    mimeType = mime,
                                    sizeBytes = cursor.getLong(sizeCol)
                                )
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }

        if (candidates.isEmpty()) return@withContext emptyList()

        val semaphore = Semaphore(6)
        val nowSec = System.currentTimeMillis() / 1000L
        coroutineScope {
            candidates.map { item ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val meta = extractMetadata(item.docUri)
                        if (meta.hasVideo) return@withPermit null
                        AudioTrackItem(
                            id = stableUriId(item.docUri),
                            title = meta.title?.takeIf { it.isNotBlank() } ?: item.fileName.substringBeforeLast('.'),
                            artist = meta.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
                            album = meta.album?.takeIf { it.isNotBlank() } ?: item.folderName,
                            folderName = item.folderName,
                            uri = item.docUri.toString(),
                            durationMs = meta.durationMs,
                            dateAddedSec = nowSec,
                            isImported = true,
                            isExported = false,
                            albumArtUri = null,
                            mimeType = item.mimeType,
                            sizeBytes = item.sizeBytes,
                            folderPath = item.folderPath
                        )
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun extractMetadata(uri: Uri): ExtractedMeta {
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var dur = 0L
        var hasVideo = false
        try {
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val hasVideoTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val videoWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            hasVideo = hasVideoTag.equals("yes", ignoreCase = true) || videoWidth > 0
        } catch (_: Throwable) {
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }

        if (dur <= 0L) {
            val extractor = MediaExtractor()
            try {
                if (uri.scheme == "file" && uri.path != null) {
                    extractor.setDataSource(uri.path!!)
                } else {
                    extractor.setDataSource(context, uri, null)
                }
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("video/")) {
                        hasVideo = true
                    }
                    if (mime.startsWith("audio/") && format.containsKey(MediaFormat.KEY_DURATION)) {
                        val us = format.getLong(MediaFormat.KEY_DURATION)
                        if (us > 0L) {
                            dur = us / 1000L
                            break
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    extractor.release()
                } catch (_: Throwable) {
                }
            }
        }
        return ExtractedMeta(title, artist, album, dur.coerceAtLeast(0L), hasVideo)
    }

    private fun stableUriId(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(24)
        for (i in 0 until 12) {
            val b = digest[i].toInt() and 0xFF
            hex.append("0123456789abcdef"[b ushr 4])
            hex.append("0123456789abcdef"[b and 0x0F])
        }
        return "uri_$hex"
    }
}

internal fun sanitizeTrackFileName(rawNewName: String): String? {
    val sanitized = rawNewName.trim()
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
        .take(80)
        .trim()
        .trimEnd('.')
    if (sanitized.isBlank()) return null
    if (sanitized == "." || sanitized == ".." || sanitized.all { it == '.' || it == '_' || it == ' ' }) {
        return null
    }
    return sanitized
}

internal fun isSafeAppManagedFile(file: File, allowedRoots: List<File>): Boolean {
    val targetCanonical = try {
        file.canonicalPath
    } catch (_: Throwable) {
        return false
    }
    return allowedRoots.any { root ->
        val rootCanonical = try {
            root.canonicalPath
        } catch (_: Throwable) {
            return@any false
        }
        targetCanonical.startsWith(rootCanonical + File.separator)
    }
}
