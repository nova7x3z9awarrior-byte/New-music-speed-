package com.example.music.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

@Immutable
data class PlaylistBackupTrackRef(
    val id: String = "",
    val uri: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val folderName: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L
)

@Immutable
data class ParsedPlaylist(
    val name: String,
    val isFavorites: Boolean = false,
    val tracks: List<PlaylistBackupTrackRef> = emptyList()
)

sealed interface ParsedPlaylistBackup {
    data class Success(
        val formatLabel: String,
        val playlists: List<ParsedPlaylist>
    ) : ParsedPlaylistBackup

    data class Error(val message: String) : ParsedPlaylistBackup
}

@Immutable
data class MergeImportResult(
    val playlists: List<PlaylistItem>,
    val playlistsImported: Int,
    val playlistsCreated: Int,
    val playlistsUpdated: Int,
    val matchedTracks: Int,
    val missingTracks: Int,
    val addedNewEntries: Int,
    val totalRefs: Int
) {
    fun formatSummaryMessage(): String {
        val plWord = if (playlistsImported == 1) "playlist" else "playlists"
        return when {
            totalRefs == 0 ->
                "Restored $playlistsImported $plWord (empty)"
            matchedTracks == 0 ->
                "Imported 0 of $totalRefs songs — none matched your library"
            missingTracks > 0 ->
                "Restored $playlistsImported $plWord ($matchedTracks of $totalRefs songs, $missingTracks missing)"
            else ->
                "Restored $playlistsImported $plWord ($matchedTracks songs)"
        }
    }
}

object PlaylistBackupManager {

    const val BACKUP_FORMAT_ID = "music_speed_playlist_backup"
    const val BACKUP_VERSION = 1
    const val MAX_BACKUP_BYTES = 5 * 1024 * 1024 // 5 MB safety limit
    private const val DURATION_TOLERANCE_MS = 2500L

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "amr", "3gp", "mka", "alac"
    )

    fun sanitizeBackupFileName(baseName: String?, extension: String): String {
        val cleaned = baseName
            ?.trim()
            ?.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), "_")
            ?.replace(Regex("\\s+"), "_")
            ?.trim('_', '.')
            ?.take(64)
            .orEmpty()
        val finalBase = cleaned.ifBlank { "playlists_backup" }
        val ext = extension.trimStart('.').lowercase(Locale.ROOT)
        return "$finalBase.$ext"
    }

    fun encodeJsonBackup(
        playlists: List<PlaylistItem>,
        tracksById: Map<String, AudioTrackItem>,
        exportedAtMs: Long = System.currentTimeMillis()
    ): String {
        val root = JSONObject()
        root.put("format", BACKUP_FORMAT_ID)
        root.put("version", BACKUP_VERSION)
        root.put("exportedAtMs", exportedAtMs)

        val playlistsArr = JSONArray()
        for (playlist in playlists) {
            val plObj = JSONObject()
            plObj.put("id", playlist.id)
            plObj.put("name", playlist.name)
            plObj.put("isFavorites", playlist.isFavorites)

            val tracksArr = JSONArray()
            for (trackId in playlist.trackIds) {
                val track = tracksById[trackId]
                val trackObj = JSONObject()
                trackObj.put("id", track?.id ?: trackId)
                if (track != null) {
                    trackObj.put("uri", track.uri)
                    trackObj.put("title", track.title)
                    trackObj.put("artist", track.artist)
                    trackObj.put("album", track.album)
                    trackObj.put("folderName", track.folderName)
                    trackObj.put("durationMs", track.durationMs)
                    trackObj.put("sizeBytes", track.sizeBytes)
                }
                tracksArr.put(trackObj)
            }
            plObj.put("tracks", tracksArr)
            playlistsArr.put(plObj)
        }
        root.put("playlists", playlistsArr)
        return root.toString(2)
    }

    fun encodeM3u8(
        playlist: PlaylistItem,
        tracksById: Map<String, AudioTrackItem>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        val cleanName = playlist.name.replace('\n', ' ').replace('\r', ' ').trim()
        if (cleanName.isNotEmpty()) {
            sb.appendLine("#PLAYLIST:$cleanName")
        }
        for (trackId in playlist.trackIds) {
            val track = tracksById[trackId] ?: continue
            val durationSec = if (track.durationMs > 0L) track.durationMs / 1000L else -1L
            val cleanTitle = track.title.replace('\n', ' ').replace('\r', ' ').trim()
            val cleanArtist = sanitizeArtist(track.artist)
                .replace('\n', ' ')
                .replace('\r', ' ')
                .trim()
            val displayLabel = if (cleanArtist.isNotEmpty()) {
                "$cleanArtist - $cleanTitle"
            } else {
                cleanTitle
            }
            sb.appendLine("#EXTINF:$durationSec,$displayLabel")
            sb.appendLine(track.uri.trim())
        }
        return sb.toString()
    }

    fun parseBackupContent(
        rawText: String,
        fileNameHint: String? = null
    ): ParsedPlaylistBackup {
        val text = rawText.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) {
            return ParsedPlaylistBackup.Error("The selected backup file is empty.")
        }

        val lowerHint = fileNameHint?.lowercase(Locale.ROOT).orEmpty()
        val looksLikeJson = text.startsWith("{") || text.startsWith("[") || lowerHint.endsWith(".json")
        if (looksLikeJson) {
            val jsonResult = parseJsonBackup(text)
            if (jsonResult is ParsedPlaylistBackup.Success) {
                return jsonResult
            }
            if (text.startsWith("{") || text.startsWith("[")) {
                return jsonResult
            }
        }

        return parseM3u8Backup(text, fileNameHint)
    }

    private fun parseJsonBackup(text: String): ParsedPlaylistBackup {
        return try {
            val playlistsArray = when {
                text.startsWith("{") -> {
                    val obj = JSONObject(text)
                    val format = obj.optString("format", "")
                    if (format.isNotEmpty() && format != BACKUP_FORMAT_ID && !obj.has("playlists")) {
                        return ParsedPlaylistBackup.Error("Unsupported backup format.")
                    }
                    obj.optJSONArray("playlists")
                        ?: return ParsedPlaylistBackup.Error("Backup file does not contain any playlists.")
                }
                text.startsWith("[") -> JSONArray(text)
                else -> return ParsedPlaylistBackup.Error("Invalid JSON backup file.")
            }

            val parsed = ArrayList<ParsedPlaylist>(playlistsArray.length())
            for (i in 0 until playlistsArray.length()) {
                val plObj = playlistsArray.optJSONObject(i) ?: continue
                val id = plObj.optString("id", "").trim()
                val rawName = plObj.optString("name", "").trim()
                val isFavorites = plObj.optBoolean("isFavorites", false) ||
                    id == PlaylistItem.FAVORITES_ID ||
                    rawName.equals(PlaylistItem.FAVORITES_NAME, ignoreCase = true)
                val name = when {
                    isFavorites -> PlaylistItem.FAVORITES_NAME
                    rawName.isNotEmpty() -> rawName
                    else -> continue
                }

                val refs = ArrayList<PlaylistBackupTrackRef>()
                val tracksArr = plObj.optJSONArray("tracks")
                if (tracksArr != null) {
                    for (j in 0 until tracksArr.length()) {
                        val tObj = tracksArr.optJSONObject(j)
                        if (tObj != null) {
                            val ref = PlaylistBackupTrackRef(
                                id = tObj.optString("id", "").trim(),
                                uri = tObj.optString("uri", "").trim(),
                                title = tObj.optString("title", "").trim(),
                                artist = tObj.optString("artist", "").trim(),
                                album = tObj.optString("album", "").trim(),
                                folderName = tObj.optString("folderName", "").trim(),
                                durationMs = tObj.optLong("durationMs", 0L).coerceAtLeast(0L),
                                sizeBytes = tObj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
                            )
                            if (ref.id.isNotEmpty() || ref.uri.isNotEmpty() || ref.title.isNotEmpty()) {
                                refs.add(ref)
                            }
                        } else {
                            val rawId = tracksArr.optString(j, "").trim()
                            if (rawId.isNotEmpty()) {
                                refs.add(PlaylistBackupTrackRef(id = rawId))
                            }
                        }
                    }
                }
                parsed.add(
                    ParsedPlaylist(
                        name = name,
                        isFavorites = isFavorites,
                        tracks = refs
                    )
                )
            }

            if (parsed.isEmpty()) {
                ParsedPlaylistBackup.Error("No valid playlists found in backup file.")
            } else {
                ParsedPlaylistBackup.Success(formatLabel = "JSON", playlists = parsed)
            }
        } catch (_: Throwable) {
            ParsedPlaylistBackup.Error("Backup file is corrupted or not valid JSON.")
        }
    }

    private fun parseM3u8Backup(
        text: String,
        fileNameHint: String?
    ): ParsedPlaylistBackup {
        val lines = text.lines()
        val hasHeader = lines.any {
            val trimmed = it.trim()
            trimmed.startsWith("#EXTM3U", ignoreCase = true) ||
                trimmed.startsWith("#EXTINF:", ignoreCase = true) ||
                trimmed.startsWith("#PLAYLIST:", ignoreCase = true)
        }

        var playlistName = fileNameHint
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.replace(Regex("\\.(m3u8?|txt)$", RegexOption.IGNORE_CASE), "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "Imported Playlist"

        var pendingTitle = ""
        var pendingArtist = ""
        var pendingDurationMs = 0L
        val refs = ArrayList<PlaylistBackupTrackRef>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("#")) {
                when {
                    line.startsWith("#PLAYLIST:", ignoreCase = true) -> {
                        val candidate = line.substringAfter(':').trim()
                        if (candidate.isNotEmpty()) playlistName = candidate
                    }
                    line.startsWith("#EXTINF:", ignoreCase = true) -> {
                        val payload = line.substringAfter(':')
                        val commaIdx = payload.indexOf(',')
                        if (commaIdx >= 0) {
                            val secStr = payload.substring(0, commaIdx).trim()
                            val sec = secStr.toDoubleOrNull()
                            pendingDurationMs = if (sec != null && sec > 0) (sec * 1000.0).toLong() else 0L
                            val label = payload.substring(commaIdx + 1).trim()
                            val sepIdx = label.indexOf(" - ")
                            if (sepIdx > 0) {
                                pendingArtist = label.substring(0, sepIdx).trim()
                                pendingTitle = label.substring(sepIdx + 3).trim()
                            } else {
                                pendingArtist = ""
                                pendingTitle = label
                            }
                        }
                    }
                }
                continue
            }

            if (!hasHeader && !looksLikeTrackPathOrUri(line)) {
                return ParsedPlaylistBackup.Error("File is not a valid playlist backup (.json or .m3u8).")
            }

            val derivedStem = extractFileStem(line)
            val derivedFolder = extractParentFolder(line)
            val title = pendingTitle.ifBlank { derivedStem }
            val ref = PlaylistBackupTrackRef(
                uri = line,
                title = title,
                artist = pendingArtist,
                folderName = derivedFolder,
                durationMs = pendingDurationMs
            )
            if (ref.uri.isNotEmpty() || ref.title.isNotEmpty()) {
                refs.add(ref)
            }
            pendingTitle = ""
            pendingArtist = ""
            pendingDurationMs = 0L
        }

        if (refs.isEmpty()) {
            return ParsedPlaylistBackup.Error("No tracks found in playlist file.")
        }

        val isFav = playlistName.equals(PlaylistItem.FAVORITES_NAME, ignoreCase = true)
        return ParsedPlaylistBackup.Success(
            formatLabel = "M3U8",
            playlists = listOf(
                ParsedPlaylist(
                    name = if (isFav) PlaylistItem.FAVORITES_NAME else playlistName,
                    isFavorites = isFav,
                    tracks = refs
                )
            )
        )
    }

    fun mergeImportedPlaylists(
        existingPlaylists: List<PlaylistItem>,
        imported: List<ParsedPlaylist>,
        availableTracks: List<AudioTrackItem>,
        idGenerator: () -> String = { UUID.randomUUID().toString() }
    ): MergeImportResult {
        val lookup = TrackLookupIndex(availableTracks)

        val result = ArrayList<PlaylistItem>(existingPlaylists.size + imported.size)
        val existingFav = existingPlaylists.firstOrNull { it.isFavorites }
        result.add(existingFav?.copy(name = PlaylistItem.FAVORITES_NAME) ?: PlaylistItem.createFavorites())
        for (pl in existingPlaylists) {
            if (!pl.isFavorites) {
                result.add(pl)
            }
        }

        var playlistsCreated = 0
        var playlistsUpdated = 0
        var matchedTracks = 0
        var missingTracks = 0
        var addedNewEntries = 0
        var totalRefs = 0

        for (parsed in imported) {
            val matchedIds = ArrayList<String>(parsed.tracks.size)
            val seenInBatch = HashSet<String>()
            for (ref in parsed.tracks) {
                totalRefs++
                val match = lookup.findMatch(ref)
                if (match != null) {
                    matchedTracks++
                    if (seenInBatch.add(match.id)) {
                        matchedIds.add(match.id)
                    }
                } else {
                    missingTracks++
                }
            }

            val existingIdx = if (parsed.isFavorites) {
                0
            } else {
                result.indexOfFirst {
                    !it.isFavorites && it.name.trim().equals(parsed.name.trim(), ignoreCase = true)
                }
            }

            if (existingIdx >= 0) {
                val target = result[existingIdx]
                val existingSet = HashSet(target.trackIds)
                val toAppend = ArrayList<String>()
                for (id in matchedIds) {
                    if (existingSet.add(id)) {
                        toAppend.add(id)
                    }
                }
                if (toAppend.isNotEmpty()) {
                    result[existingIdx] = target.copy(trackIds = target.trackIds + toAppend)
                    addedNewEntries += toAppend.size
                }
                playlistsUpdated++
            } else {
                val cleanName = parsed.name.trim().ifBlank { "Imported Playlist" }
                result.add(
                    PlaylistItem(
                        id = idGenerator(),
                        name = cleanName,
                        trackIds = matchedIds
                    )
                )
                addedNewEntries += matchedIds.size
                playlistsCreated++
            }
        }

        return MergeImportResult(
            playlists = result,
            playlistsImported = imported.size,
            playlistsCreated = playlistsCreated,
            playlistsUpdated = playlistsUpdated,
            matchedTracks = matchedTracks,
            missingTracks = missingTracks,
            addedNewEntries = addedNewEntries,
            totalRefs = totalRefs
        )
    }

    private fun looksLikeTrackPathOrUri(line: String): Boolean {
        val lower = line.lowercase(Locale.ROOT)
        if (lower.startsWith("content://") || lower.startsWith("file://") ||
            lower.startsWith("http://") || lower.startsWith("https://")
        ) {
            return true
        }
        val ext = lower.substringAfterLast('.', "")
        return ext in AUDIO_EXTENSIONS
    }

    private fun extractFileStem(pathOrUri: String): String {
        val decoded = decodePercentSimple(pathOrUri)
        val lastSeg = decoded.substringAfterLast('/').substringAfterLast('\\')
        val withoutQuery = lastSeg.substringBefore('?').substringBefore('#')
        val ext = withoutQuery.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return if (ext in AUDIO_EXTENSIONS) {
            withoutQuery.substringBeforeLast('.')
        } else {
            withoutQuery
        }.trim()
    }

    private fun extractParentFolder(pathOrUri: String): String {
        val decoded = decodePercentSimple(pathOrUri).replace('\\', '/')
        val withoutQuery = decoded.substringBefore('?').substringBefore('#')
        val slash = withoutQuery.lastIndexOf('/')
        if (slash <= 0) return ""
        val parent = withoutQuery.substring(0, slash)
        return parent.substringAfterLast('/').trim()
    }

    private fun decodePercentSimple(value: String): String {
        if (!value.contains('%')) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '%' && i + 2 < value.length) {
                val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    sb.append(hex.toChar())
                    i += 3
                    continue
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun sanitizeArtist(raw: String): String {
        val trimmed = raw.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        return if (lower == "<unknown>" || lower == "unknown" || lower == "unknown artist") "" else trimmed
    }

    private fun normalizeText(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
    }

    private fun normalizeStem(raw: String): String {
        if (raw.isBlank()) return ""
        val noExt = run {
            val ext = raw.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (ext in AUDIO_EXTENSIONS) raw.substringBeforeLast('.') else raw
        }
        return noExt
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
    }

    private class TrackLookupIndex(tracks: List<AudioTrackItem>) {
        private val byId = HashMap<String, AudioTrackItem>(tracks.size * 2)
        private val byUri = HashMap<String, AudioTrackItem>(tracks.size * 2)
        private val byTitleArtist = HashMap<String, MutableList<AudioTrackItem>>()
        private val byTitle = HashMap<String, MutableList<AudioTrackItem>>()
        private val byStem = HashMap<String, MutableList<AudioTrackItem>>()

        init {
            for (track in tracks) {
                byId.putIfAbsent(track.id, track)
                if (track.uri.isNotBlank()) {
                    byUri.putIfAbsent(track.uri, track)
                }
                val normTitle = normalizeText(track.title)
                val normArtist = normalizeText(sanitizeArtist(track.artist))
                if (normTitle.isNotEmpty()) {
                    byTitle.getOrPut(normTitle) { ArrayList(2) }.add(track)
                    if (normArtist.isNotEmpty()) {
                        byTitleArtist.getOrPut("$normTitle|$normArtist") { ArrayList(2) }.add(track)
                    }
                    val stemFromTitle = normalizeStem(track.title)
                    if (stemFromTitle.isNotEmpty()) {
                        byStem.getOrPut(stemFromTitle) { ArrayList(2) }.add(track)
                    }
                }
                val stemFromUri = normalizeStem(extractFileStem(track.uri))
                if (stemFromUri.isNotEmpty() && !stemFromUri.all { it.isDigit() }) {
                    byStem.getOrPut(stemFromUri) { ArrayList(2) }.add(track)
                }
            }
        }

        fun findMatch(ref: PlaylistBackupTrackRef): AudioTrackItem? {
            // 1. Exact ID
            if (ref.id.isNotEmpty()) {
                byId[ref.id]?.let { return it }
            }
            // 2. Exact URI
            if (ref.uri.isNotEmpty()) {
                byUri[ref.uri]?.let { return it }
            }

            val normTitle = normalizeText(ref.title)
            val normArtist = normalizeText(sanitizeArtist(ref.artist))
            val normFolder = normalizeText(ref.folderName)

            // 3. Normalized title + artist + duration tolerance
            if (normTitle.isNotEmpty() && normArtist.isNotEmpty()) {
                val candidates = byTitleArtist["$normTitle|$normArtist"]
                if (!candidates.isNullOrEmpty()) {
                    pickBestCandidate(candidates, ref.durationMs, ref.sizeBytes, normFolder)?.let { return it }
                }
            }

            // 4. Normalized title + sizeBytes (exact file size match survives tag changes)
            if (normTitle.isNotEmpty() && ref.sizeBytes > 0L) {
                val sizeMatches = byTitle[normTitle]?.filter { it.sizeBytes == ref.sizeBytes }
                if (!sizeMatches.isNullOrEmpty()) {
                    return sizeMatches.first()
                }
            }

            // 5. Normalized title + duration tolerance (handles missing/changed artist)
            if (normTitle.isNotEmpty() && ref.durationMs > 0L) {
                val durMatch = byTitle[normTitle]
                    ?.filter { it.durationMs > 0L && abs(it.durationMs - ref.durationMs) <= DURATION_TOLERANCE_MS }
                    ?.minByOrNull { abs(it.durationMs - ref.durationMs) }
                if (durMatch != null) return durMatch
            }

            // 6. Normalized title + folderName
            if (normTitle.isNotEmpty() && normFolder.isNotEmpty()) {
                val folderMatch = byTitle[normTitle]?.firstOrNull {
                    normalizeText(it.folderName) == normFolder
                }
                if (folderMatch != null) return folderMatch
            }

            // 7. Normalized title exact single fallback (when no conflicting duration/size)
            if (normTitle.isNotEmpty()) {
                val titleCandidates = byTitle[normTitle]
                if (!titleCandidates.isNullOrEmpty() && titleCandidates.size == 1) {
                    val only = titleCandidates.first()
                    val durationCompatible = ref.durationMs <= 0L || only.durationMs <= 0L ||
                        abs(only.durationMs - ref.durationMs) <= DURATION_TOLERANCE_MS
                    if (durationCompatible) return only
                }
            }

            // 8. M3U8 file stem fallback (e.g., "Music/Rock/My_Song.mp3")
            val refStem = normalizeStem(
                if (ref.title.isNotBlank()) ref.title else extractFileStem(ref.uri)
            ).ifBlank { normalizeStem(extractFileStem(ref.uri)) }
            if (refStem.isNotEmpty()) {
                val stemCandidates = byStem[refStem]
                if (!stemCandidates.isNullOrEmpty()) {
                    val filtered = if (ref.durationMs > 0L) {
                        stemCandidates.filter {
                            it.durationMs <= 0L || abs(it.durationMs - ref.durationMs) <= DURATION_TOLERANCE_MS
                        }
                    } else {
                        stemCandidates
                    }
                    if (filtered.isNotEmpty()) {
                        if (normFolder.isNotEmpty()) {
                            filtered.firstOrNull { normalizeText(it.folderName) == normFolder }?.let { return it }
                        }
                        if (filtered.size == 1 || ref.durationMs > 0L) {
                            return filtered.minByOrNull {
                                if (ref.durationMs > 0L && it.durationMs > 0L) abs(it.durationMs - ref.durationMs) else 0L
                            }
                        }
                    }
                }
            }

            return null
        }

        private fun pickBestCandidate(
            candidates: List<AudioTrackItem>,
            targetDurationMs: Long,
            targetSizeBytes: Long,
            normFolder: String
        ): AudioTrackItem? {
            if (targetSizeBytes > 0L) {
                candidates.firstOrNull { it.sizeBytes == targetSizeBytes }?.let { return it }
            }
            if (targetDurationMs > 0L) {
                val withinTolerance = candidates
                    .filter { it.durationMs > 0L && abs(it.durationMs - targetDurationMs) <= DURATION_TOLERANCE_MS }
                    .minByOrNull { abs(it.durationMs - targetDurationMs) }
                if (withinTolerance != null) return withinTolerance
            }
            if (normFolder.isNotEmpty()) {
                candidates.firstOrNull { normalizeText(it.folderName) == normFolder }?.let { return it }
            }
            if (targetDurationMs <= 0L) {
                return candidates.firstOrNull()
            }
            // Allow matching if local track has unknown duration
            return candidates.firstOrNull { it.durationMs <= 0L }
        }
    }
}
