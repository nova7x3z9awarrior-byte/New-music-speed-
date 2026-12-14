package com.example.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class MediaLibraryScanner(private val context: Context) {

    private data class ExtractedMeta(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long
    )

    private val localFileMetaCache = ConcurrentHashMap<String, ExtractedMeta>()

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
            MediaStore.Audio.Media.ALBUM_ID,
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
        val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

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
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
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
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L
                    val artUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBaseUri, albumId).toString()
                    } else null

                    val rawTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: cursor.getString(nameCol)?.substringBeforeLast('.')
                        ?: "Audio $id"
                    val artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        ?: "<unknown artist>"
                    val album = cursor.getString(albumCol)?.takeIf { it.isNotBlank() } ?: "Unknown Album"

                    val folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                        val rel = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                        bucket?.takeIf { it.isNotBlank() }
                            ?: rel?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                            ?: "Music"
                    } else {
                        val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                        path?.let { File(it).parentFile?.name }?.takeIf { it.isNotBlank() } ?: "Music"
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
                            isRecorded = false,
                            isImported = false,
                            isExported = false,
                            albumArtUri = artUri,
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

    suspend fun scanAppRecordings(): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        scanInternalDir(
            dirName = "Recordings",
            idPrefix = "rec_",
            artistLabel = "Voice Recording",
            albumLabel = "Recordings",
            folderLabel = "Recordings",
            isRecorded = true,
            isExported = false
        )
    }

    suspend fun scanAppExports(): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        scanInternalDir(
            dirName = "Exports",
            idPrefix = "exp_",
            artistLabel = "Music Speed Export",
            albumLabel = "Exports",
            folderLabel = "Music Speed",
            isRecorded = false,
            isExported = true
        )
    }

    private fun scanInternalDir(
        dirName: String,
        idPrefix: String,
        artistLabel: String,
        albumLabel: String,
        folderLabel: String,
        isRecorded: Boolean,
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
            val meta = localFileMetaCache.getOrPut(cacheKey) { extractMetadata(uri) }
            val ext = file.extension.lowercase()
            val mime = if (ext == "wav") "audio/wav" else "audio/mp4"
            AudioTrackItem(
                id = "$idPrefix${file.name}",
                title = file.nameWithoutExtension,
                artist = artistLabel,
                album = albumLabel,
                folderName = folderLabel,
                uri = uri.toString(),
                durationMs = meta.durationMs,
                dateAddedSec = file.lastModified() / 1000L,
                isRecorded = isRecorded,
                isImported = false,
                isExported = isExported,
                albumArtUri = null,
                mimeType = mime,
                sizeBytes = file.length()
            )
        }
    }

    suspend fun renameLocalFile(track: AudioTrackItem, rawNewName: String): AudioTrackItem? =
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(track.uri)
            if (uri.scheme != "file" || uri.path == null) return@withContext null
            val currentFile = File(uri.path!!)
            if (!currentFile.exists()) return@withContext null

            val sanitized = rawNewName.trim()
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .take(80)
                .trim()
            if (sanitized.isBlank()) return@withContext null

            val ext = currentFile.extension.ifBlank { "m4a" }
            val parent = currentFile.parentFile ?: return@withContext null
            var targetFile = File(parent, "$sanitized.$ext")
            if (targetFile.absolutePath == currentFile.absolutePath) return@withContext track
            if (targetFile.exists()) {
                targetFile = File(parent, "${sanitized}_${System.currentTimeMillis() % 10000}.$ext")
            }

            if (!currentFile.renameTo(targetFile)) return@withContext null
            val prefix = if (track.isRecorded) "rec_" else "exp_"
            track.copy(
                id = "$prefix${targetFile.name}",
                title = targetFile.nameWithoutExtension,
                uri = Uri.fromFile(targetFile).toString(),
                dateAddedSec = targetFile.lastModified() / 1000L
            )
        }

    suspend fun deleteLocalFile(track: AudioTrackItem): Boolean = withContext(Dispatchers.IO) {
        val uri = Uri.parse(track.uri)
        if (uri.scheme != "file" || uri.path == null) return@withContext false
        val file = File(uri.path!!)
        try {
            file.exists() && file.delete()
        } catch (_: Throwable) {
            false
        }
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
                id = "uri_${uri.toString().hashCode()}",
                title = cleanTitle,
                artist = meta.artist?.takeIf { it.isNotBlank() } ?: "<unknown artist>",
                album = meta.album?.takeIf { it.isNotBlank() } ?: folderLabel,
                folderName = folderLabel,
                uri = uri.toString(),
                durationMs = meta.durationMs,
                dateAddedSec = System.currentTimeMillis() / 1000L,
                isRecorded = false,
                isImported = true,
                isExported = false,
                albumArtUri = null,
                mimeType = mimeType,
                sizeBytes = sizeBytes
            )
        }

    suspend fun scanSafFolderTree(treeUri: Uri): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<AudioTrackItem>()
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

        while (queue.isNotEmpty() && result.size < maxAudioFiles) {
            val node = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, node.docId)
            try {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext() && result.size < maxAudioFiles) {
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
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val meta = extractMetadata(docUri)
                            result.add(
                                AudioTrackItem(
                                    id = "uri_${docUri.toString().hashCode()}",
                                    title = meta.title?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                                    artist = meta.artist?.takeIf { it.isNotBlank() } ?: "<unknown artist>",
                                    album = meta.album?.takeIf { it.isNotBlank() } ?: node.folderName,
                                    folderName = node.folderName,
                                    uri = docUri.toString(),
                                    durationMs = meta.durationMs,
                                    dateAddedSec = System.currentTimeMillis() / 1000L,
                                    isRecorded = false,
                                    isImported = true,
                                    isExported = false,
                                    albumArtUri = null,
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
        result
    }

    private fun extractMetadata(uri: Uri): ExtractedMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            ExtractedMeta(title, artist, album, dur)
        } catch (_: Throwable) {
            ExtractedMeta(null, null, null, 0L)
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }
}
