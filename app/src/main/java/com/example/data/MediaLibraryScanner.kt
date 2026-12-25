package com.example.data

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

sealed class DeleteFileResult {
    data object Deleted : DeleteFileResult()
    data class RequiresUserConsent(val intentSender: IntentSender) : DeleteFileResult()
    data class Failed(val reason: String) : DeleteFileResult()
}

class MediaLibraryScanner(private val context: Context) {

    private data class ExtractedMeta(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long
    )

    private val localFileMetaCache = LruCache<String, ExtractedMeta>(512)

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
            MediaStore.Audio.Media.SIZE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.Audio.Media.DATA)
        }

        val selectionBuilder = StringBuilder()
        selectionBuilder.append("${MediaStore.Audio.Media.DURATION} >= ?")
        selectionBuilder.append(" AND (${MediaStore.Audio.Media.IS_RINGTONE} = 0 OR ${MediaStore.Audio.Media.IS_RINGTONE} IS NULL)")
        selectionBuilder.append(" AND (${MediaStore.Audio.Media.IS_ALARM} = 0 OR ${MediaStore.Audio.Media.IS_ALARM} IS NULL)")
        selectionBuilder.append(" AND (${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 OR ${MediaStore.Audio.Media.IS_NOTIFICATION} IS NULL)")
        if (musicFilesOnly) {
            selectionBuilder.append(" AND ${MediaStore.Audio.Media.IS_MUSIC} != 0")
        }

        val selectionArgs = arrayOf(minDurationMs.coerceAtLeast(500L).toString())
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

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
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val rawTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: cursor.getString(nameCol)?.substringBeforeLast('.')
                        ?: "Audio $id"
                    val artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        ?: "Unknown Artist"
                    val rawAlbum = cursor.getString(albumCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                    val album = rawAlbum ?: "Unknown Album"

                    var isAppExported = false
                    val folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                        val rel = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                        if (bucket.equals("Music Speed", ignoreCase = true) ||
                            (rel?.contains("Music Speed", ignoreCase = true) == true)
                        ) {
                            isAppExported = true
                        }
                        bucket?.takeIf { it.isNotBlank() }
                            ?: rel?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                            ?: "Music"
                    } else {
                        val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                        val parentName = path?.let { File(it).parentFile?.name }
                        if (parentName.equals("Music Speed", ignoreCase = true)) {
                            isAppExported = true
                        }
                        parentName?.takeIf { it.isNotBlank() } ?: "Music"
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
                            mimeType = cursor.getString(mimeCol) ?: "audio/*",
                            sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Throwable) {
        }
        result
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
                sizeBytes = file.length()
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
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(track.uri)
            val sanitized = sanitizeTrackFileName(rawNewName) ?: return@withContext null

            if (uri.scheme == "content" && track.isExported) {
                return@withContext try {
                    val ext = when {
                        track.mimeType.contains("wav", ignoreCase = true) -> "wav"
                        track.mimeType.contains("flac", ignoreCase = true) -> "flac"
                        else -> "m4a"
                    }
                    val values = ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, "$sanitized.$ext")
                        put(MediaStore.Audio.Media.TITLE, sanitized)
                    }
                    val updatedRows = context.contentResolver.update(uri, values, null, null)
                    if (updatedRows > 0) {
                        track.copy(title = sanitized)
                    } else null
                } catch (sec: SecurityException) {
                    Log.w("MediaLibraryScanner", "Rename denied by scoped storage for ${track.uri}", sec)
                    null
                } catch (_: Throwable) {
                    null
                }
            }

            if (uri.scheme != "file" || uri.path == null) return@withContext null
            val currentFile = File(uri.path!!)
            if (!currentFile.exists()) return@withContext null

            val ext = currentFile.extension.ifBlank { "m4a" }
            val parent = currentFile.parentFile ?: return@withContext null
            val parentCanonical = try {
                parent.canonicalPath
            } catch (_: Throwable) {
                return@withContext null
            }
            var targetFile = File(parent, "$sanitized.$ext")
            val initialCanonical = try {
                targetFile.canonicalPath
            } catch (_: Throwable) {
                return@withContext null
            }
            if (!initialCanonical.startsWith(parentCanonical + File.separator)) {
                return@withContext null
            }
            if (initialCanonical == currentFile.canonicalPath) return@withContext track
            if (targetFile.exists()) {
                targetFile = File(parent, "${sanitized}_${System.currentTimeMillis() % 10000}.$ext")
                val collisionCanonical = try {
                    targetFile.canonicalPath
                } catch (_: Throwable) {
                    return@withContext null
                }
                if (!collisionCanonical.startsWith(parentCanonical + File.separator)) {
                    return@withContext null
                }
            }

            if (!currentFile.renameTo(targetFile)) return@withContext null
            val newUri = Uri.fromFile(targetFile)
            track.copy(
                id = if (track.isExported) "exp_${targetFile.name}" else stableUriId(newUri),
                title = targetFile.nameWithoutExtension,
                uri = newUri.toString(),
                dateAddedSec = targetFile.lastModified() / 1000L
            )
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

            val meta = extractMetadata(uri)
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
                sizeBytes = sizeBytes
            )
        }

    suspend fun scanSafFolderTree(treeUri: Uri): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        data class CandidateFile(
            val docUri: Uri,
            val folderName: String,
            val fileName: String,
            val mimeType: String,
            val sizeBytes: Long
        )

        val candidates = mutableListOf<CandidateFile>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootFolderName = rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Music Folder" }

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        data class FolderNode(val docId: String, val folderName: String, val depth: Int)
        val queue = ArrayDeque<FolderNode>()
        queue.add(FolderNode(rootDocId, rootFolderName, 0))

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
                                queue.add(
                                    FolderNode(
                                        docId = childId,
                                        folderName = name.ifBlank { node.folderName },
                                        depth = node.depth + 1
                                    )
                                )
                            }
                            continue
                        }

                        val isAudio = mime.startsWith("audio/") ||
                            name.endsWith(".mp3", true) ||
                            name.endsWith(".wav", true) ||
                            name.endsWith(".m4a", true) ||
                            name.endsWith(".flac", true) ||
                            name.endsWith(".ogg", true) ||
                            name.endsWith(".aac", true)

                        if (isAudio) {
                            candidates.add(
                                CandidateFile(
                                    docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId),
                                    folderName = node.folderName,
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
                            sizeBytes = item.sizeBytes
                        )
                    }
                }
            }.awaitAll()
        }
    }

    private fun extractMetadata(uri: Uri): ExtractedMeta {
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var dur = 0L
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
        return ExtractedMeta(title, artist, album, dur.coerceAtLeast(0L))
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
