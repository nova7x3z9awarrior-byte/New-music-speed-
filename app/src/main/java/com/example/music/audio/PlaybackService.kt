package com.example.music.audio

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.music.data.AppSettingsRepository
import com.example.music.ui.components.TrackArtworkLoader
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared real-time DSP and playback-policy bridge so slider updates, EQ, Reverb mix,
 * formant settings, and policy flags reach the active audio service immediately.
 */
object DspEngineController {
    @Volatile
    private var timePitchProcessor: NaturalTimePitchAudioProcessor? = null

    @Volatile
    private var equalizerProcessor: EqualizerAudioProcessor? = null

    @Volatile
    private var reverbProcessor: FreeverbAudioProcessor? = null

    @Volatile
    private var serviceInstance: PlaybackService? = null

    @Volatile
    var hasInitializedFromPrefs: Boolean = false

    @Volatile
    var currentTempoPercent: Float = 100f
        private set

    @Volatile
    var currentPitchSemitones: Float = 0f
        private set

    @Volatile
    var currentPitchCents: Int = 0
        private set

    @Volatile
    var currentReverbEnabled: Boolean = false
        private set

    @Volatile
    var currentReverbPreset: ReverbPreset = ReverbPreset.ROOM
        private set

    @Volatile
    var currentReverbWetMix: Float = ReverbPreset.ROOM.wetMix
        private set

    @Volatile
    var currentReverbDryMix: Float = ReverbPreset.ROOM.dryMix
        private set

    @Volatile
    var currentReverbRoomSize: Float = ReverbPreset.ROOM.roomSize
        private set

    @Volatile
    var currentEqualizerSettings: EqualizerSettings = EqualizerSettings()
        private set

    @Volatile
    var currentQualityMode: DspQualityMode = DspQualityMode.HIGH_PRECISION
        private set

    @Volatile
    var currentPreserveFormants: Boolean = true
        private set

    @Volatile
    var backgroundPlaybackEnabled: Boolean = true
        private set

    @Volatile
    var pauseOnHeadsetUnplug: Boolean = true
        private set

    @Volatile
    var ignoreAudioFocus: Boolean = false
        private set

    @Volatile
    var placeholderIsDark: Boolean = true
        private set

    @Volatile
    var placeholderAccentArgb: Int = 0xFF6366F1.toInt()
        private set

    @Volatile
    var placeholderSurfaceHoverArgb: Int = 0xFF1D1F22.toInt()
        private set

    @Volatile
    var placeholderCardBgArgb: Int = 0xFF121316.toInt()
        private set

    @Volatile
    var placeholderLightPillArgb: Int = 0xFFEFEFF2.toInt()
        private set

    @Volatile
    var placeholderSurfaceElevatedArgb: Int = 0xFF151618.toInt()
        private set

    @Volatile
    var speedEffectsBypassed: Boolean = false
        private set

    @Volatile
    var crossfadeSeconds: Int = 0
        private set

    fun updatePlaceholderTheme(
        isDark: Boolean,
        accentArgb: Int,
        surfaceHoverArgb: Int,
        cardBgArgb: Int,
        lightPillArgb: Int,
        surfaceElevatedArgb: Int = 0xFF151618.toInt()
    ) {
        val changed = placeholderIsDark != isDark ||
            placeholderAccentArgb != accentArgb ||
            placeholderSurfaceHoverArgb != surfaceHoverArgb ||
            placeholderCardBgArgb != cardBgArgb ||
            placeholderLightPillArgb != lightPillArgb ||
            placeholderSurfaceElevatedArgb != surfaceElevatedArgb
        placeholderIsDark = isDark
        placeholderAccentArgb = accentArgb
        placeholderSurfaceHoverArgb = surfaceHoverArgb
        placeholderCardBgArgb = cardBgArgb
        placeholderLightPillArgb = lightPillArgb
        placeholderSurfaceElevatedArgb = surfaceElevatedArgb
        if (changed) {
            serviceInstance?.refreshNotificationPlaceholder()
        }
    }

    fun placeholderThemeKey(): String =
        "$placeholderIsDark:$placeholderAccentArgb:$placeholderSurfaceHoverArgb:$placeholderCardBgArgb:$placeholderLightPillArgb:$placeholderSurfaceElevatedArgb"

    const val SLEEP_TIMER_END_OF_TRACK = -1

    private val _sleepTimerRemainingSec = MutableStateFlow(0)
    val sleepTimerRemainingSec: StateFlow<Int> = _sleepTimerRemainingSec.asStateFlow()

    private val _sleepTimerSelectedMinutes = MutableStateFlow(0)
    val sleepTimerSelectedMinutes: StateFlow<Int> = _sleepTimerSelectedMinutes.asStateFlow()

    private val _shuffleOrderIndices = MutableStateFlow<List<Int>>(emptyList())
    val shuffleOrderIndices: StateFlow<List<Int>> = _shuffleOrderIndices.asStateFlow()

    private val _sleepTimerFinishedEvent = MutableStateFlow(0L)
    val sleepTimerFinishedEvent: StateFlow<Long> = _sleepTimerFinishedEvent.asStateFlow()

    @Volatile
    private var pendingSleepTimerMinutes: Int? = null

    @Volatile
    private var pendingShuffleRestore: Triple<List<Int>, Int, Int>? = null

    internal fun attachService(
        service: PlaybackService,
        tp: NaturalTimePitchAudioProcessor,
        eq: EqualizerAudioProcessor,
        rv: FreeverbAudioProcessor
    ) {
        serviceInstance = service
        timePitchProcessor = tp
        equalizerProcessor = eq
        reverbProcessor = rv
        tp.setTempo(if (speedEffectsBypassed) 1.0f else (currentTempoPercent / 100f).coerceIn(0.25f, 3.0f))
        tp.setPitchSemitonesAndCents(
            if (speedEffectsBypassed) 0f else currentPitchSemitones,
            if (speedEffectsBypassed) 0 else currentPitchCents
        )
        tp.setQualityMode(currentQualityMode)
        tp.setPreserveFormants(currentPreserveFormants)
        tp.snapTargetsImmediate()
        eq.setSettings(currentEqualizerSettings)
        eq.snapTargetsImmediate()
        rv.setReverb(
            enabled = if (speedEffectsBypassed) false else currentReverbEnabled,
            preset = currentReverbPreset,
            wetMix = currentReverbWetMix,
            dryMix = currentReverbDryMix,
            roomSize = currentReverbRoomSize
        )
        rv.snapTargetsImmediate()
        service.applyHeadsetUnplugPolicy(pauseOnHeadsetUnplug)
        service.applyAudioFocusPolicy(ignoreAudioFocus)
        service.applyCrossfadePolicy(crossfadeSeconds)

        val pendingTimer = pendingSleepTimerMinutes
        pendingSleepTimerMinutes = null
        if (pendingTimer != null) {
            service.setSleepTimerMinutes(pendingTimer)
        }
        val pendingShuffle = pendingShuffleRestore
        pendingShuffleRestore = null
        if (pendingShuffle != null) {
            service.restoreShuffleOrder(pendingShuffle.first, pendingShuffle.second, pendingShuffle.third)
        }
    }

    internal fun detachService() {
        serviceInstance = null
        timePitchProcessor = null
        equalizerProcessor = null
        reverbProcessor = null
    }

    fun setSpeedEffectsBypassed(bypassed: Boolean) {
        speedEffectsBypassed = bypassed
        if (bypassed) {
            timePitchProcessor?.let {
                it.setTempo(1.0f)
                it.setPitchSemitones(0f)
            }
            reverbProcessor?.setReverb(
                enabled = false,
                preset = currentReverbPreset,
                wetMix = currentReverbWetMix,
                dryMix = currentReverbDryMix,
                roomSize = currentReverbRoomSize
            )
        } else {
            timePitchProcessor?.let {
                it.setTempo((currentTempoPercent / 100f).coerceIn(0.25f, 3.0f))
                it.setPitchSemitonesAndCents(currentPitchSemitones, currentPitchCents)
            }
            reverbProcessor?.setReverb(
                enabled = currentReverbEnabled,
                preset = currentReverbPreset,
                wetMix = currentReverbWetMix,
                dryMix = currentReverbDryMix,
                roomSize = currentReverbRoomSize
            )
        }
    }

    fun updateTempoAndPitch(tempoPercent: Float, pitchSemitones: Float, pitchCents: Int = currentPitchCents) {
        currentTempoPercent = tempoPercent.coerceIn(25f, 300f)
        currentPitchSemitones = pitchSemitones.coerceIn(-12f, 12f)
        currentPitchCents = pitchCents.coerceIn(-50, 50)
        timePitchProcessor?.let {
            it.setTempo(if (speedEffectsBypassed) 1.0f else currentTempoPercent / 100f)
            it.setPitchSemitonesAndCents(
                if (speedEffectsBypassed) 0f else currentPitchSemitones,
                if (speedEffectsBypassed) 0 else currentPitchCents
            )
        }
    }

    fun updateReverb(
        enabled: Boolean,
        preset: ReverbPreset,
        wetMix: Float = currentReverbWetMix,
        dryMix: Float = currentReverbDryMix,
        roomSize: Float = currentReverbRoomSize
    ) {
        currentReverbEnabled = enabled
        currentReverbPreset = preset
        currentReverbWetMix = wetMix.coerceIn(0f, 1f)
        currentReverbDryMix = dryMix.coerceIn(0f, 1f)
        currentReverbRoomSize = roomSize.coerceIn(0.05f, 0.98f)
        reverbProcessor?.setReverb(
            enabled = if (speedEffectsBypassed) false else enabled,
            preset = preset,
            wetMix = currentReverbWetMix,
            dryMix = currentReverbDryMix,
            roomSize = currentReverbRoomSize
        )
    }

    fun updateEqualizer(settings: EqualizerSettings) {
        currentEqualizerSettings = settings
        equalizerProcessor?.setSettings(settings)
    }

    fun updateQualityMode(mode: DspQualityMode) {
        currentQualityMode = mode
        timePitchProcessor?.setQualityMode(mode)
    }

    fun updatePreserveFormants(enabled: Boolean) {
        currentPreserveFormants = enabled
        timePitchProcessor?.setPreserveFormants(enabled)
    }

    fun updateBackgroundPlaybackEnabled(enabled: Boolean) {
        backgroundPlaybackEnabled = enabled
    }

    fun updatePauseOnHeadsetUnplug(enabled: Boolean) {
        pauseOnHeadsetUnplug = enabled
        serviceInstance?.applyHeadsetUnplugPolicy(enabled)
    }

    fun updateIgnoreAudioFocus(enabled: Boolean) {
        ignoreAudioFocus = enabled
        serviceInstance?.applyAudioFocusPolicy(enabled)
    }

    fun updateCrossfadeSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, 10)
        crossfadeSeconds = clamped
        serviceInstance?.applyCrossfadePolicy(clamped)
    }

    internal fun publishSleepTimer(remainingSec: Int, selectedMinutes: Int) {
        _sleepTimerRemainingSec.value = remainingSec.coerceAtLeast(0)
        _sleepTimerSelectedMinutes.value = if (selectedMinutes == SLEEP_TIMER_END_OF_TRACK) {
            SLEEP_TIMER_END_OF_TRACK
        } else {
            selectedMinutes.coerceAtLeast(0)
        }
    }

    internal fun notifySleepTimerFinished() {
        _sleepTimerFinishedEvent.value = System.currentTimeMillis()
    }

    internal fun publishShuffleOrder(indices: List<Int>) {
        _shuffleOrderIndices.value = indices
    }

    fun setSleepTimerMinutes(minutes: Int) {
        val service = serviceInstance
        if (service != null) {
            pendingSleepTimerMinutes = null
            service.setSleepTimerMinutes(minutes)
        } else if (minutes == SLEEP_TIMER_END_OF_TRACK) {
            pendingSleepTimerMinutes = SLEEP_TIMER_END_OF_TRACK
            publishSleepTimer(0, SLEEP_TIMER_END_OF_TRACK)
        } else if (minutes <= 0) {
            pendingSleepTimerMinutes = null
            publishSleepTimer(0, 0)
        } else {
            pendingSleepTimerMinutes = minutes
            publishSleepTimer(minutes * 60, minutes)
        }
    }

    fun clearPendingSleepTimer() {
        pendingSleepTimerMinutes = null
    }

    fun cancelSleepTimer() {
        setSleepTimerMinutes(0)
    }

    fun restoreShuffleOrder(
        savedOrder: List<Int>,
        itemCount: Int,
        currentIndex: Int,
        deferUntilPlaylistChange: Boolean = false
    ) {
        val service = serviceInstance
        if (service != null) {
            pendingShuffleRestore = null
            service.restoreShuffleOrder(savedOrder, itemCount, currentIndex, deferUntilPlaylistChange)
        } else {
            pendingShuffleRestore = Triple(savedOrder, itemCount, currentIndex)
            publishShuffleOrder(savedOrder)
        }
    }

    fun rebuildShuffleOrder(
        itemCount: Int,
        currentIndex: Int,
        deferUntilPlaylistChange: Boolean = false
    ) {
        pendingShuffleRestore = null
        val service = serviceInstance ?: return
        service.rebuildShuffleOrder(itemCount, currentIndex, deferUntilPlaylistChange)
    }

    fun ensureShuffleOrderSize(itemCount: Int, currentIndex: Int) {
        val service = serviceInstance ?: return
        service.ensureShuffleOrderSize(itemCount, currentIndex)
    }

    fun placeIndexNextInShuffle(targetIndex: Int, currentIndex: Int, itemCount: Int) {
        val service = serviceInstance ?: return
        service.placeIndexNextInShuffle(targetIndex, currentIndex, itemCount)
    }

    fun moveExistingIndexNextInShuffle(targetIndex: Int, currentIndex: Int, itemCount: Int) {
        val service = serviceInstance ?: return
        service.moveExistingIndexNextInShuffle(targetIndex, currentIndex, itemCount)
    }

    fun moveShuffleOrderDisplayItem(fromDisplayIdx: Int, toDisplayIdx: Int) {
        val service = serviceInstance ?: return
        service.moveShuffleOrderDisplayItem(fromDisplayIdx, toDisplayIdx)
    }

    fun syncShuffleOrderOnAdd(insertAt: Int, currentIndex: Int, newCount: Int) {
        val service = serviceInstance ?: return
        service.syncShuffleOrderOnAdd(insertAt, currentIndex, newCount)
    }

    fun syncShuffleOrderOnRemove(removedIndex: Int, newCount: Int) {
        val service = serviceInstance ?: return
        service.syncShuffleOrderOnRemove(removedIndex, newCount)
    }

    fun syncShuffleOrderOnMove(fromIndex: Int, toIndex: Int) {
        val service = serviceInstance ?: return
        service.syncShuffleOrderOnMove(fromIndex, toIndex)
    }

    fun clearShuffleOrder() {
        val service = serviceInstance ?: return
        service.clearShuffleOrder()
    }

    fun removeFromShuffleHistory(mediaId: String) {
        serviceInstance?.removeFromShuffleHistory(mediaId)
    }

    fun clearShuffleHistory() {
        serviceInstance?.clearShuffleHistory()
    }

    fun getShuffleHistorySnapshot(maxCount: Int = 30): List<String> {
        return serviceInstance?.getShuffleHistorySnapshot(maxCount) ?: emptyList()
    }

    fun restoreShuffleHistory(ids: List<String>) {
        serviceInstance?.restoreShuffleHistory(ids)
    }

    internal fun snapAllTargetsImmediate() {
        timePitchProcessor?.snapTargetsImmediate()
        equalizerProcessor?.snapTargetsImmediate()
        reverbProcessor?.snapTargetsImmediate()
    }

    fun stopAndShutdownIfActive() {
        val service = serviceInstance ?: return
        service.shutdownGracefully()
    }
}

/**
 * Loads notification/session artwork strictly from each track's own embedded picture tags.
 * Tracks without embedded artwork always resolve to the app's Music Note placeholder bitmap
 * so SystemUI / MediaStore never retain or steal another song's cover art.
 */
@OptIn(UnstableApi::class)
internal class EmbeddedTrackBitmapLoader(context: Context) : BitmapLoader {

    private val appContext = context.applicationContext
    private val executor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val bitmapCache = LruCache<String, Bitmap>(12)
    private val missingArtworkCache = LruCache<String, Boolean>(128)
    @Volatile
    private var cachedPlaceholderKey: String? = null
    @Volatile
    private var cachedPlaceholderBitmap: Bitmap? = null

    val placeholderBitmap: Bitmap
        get() {
            val key = DspEngineController.placeholderThemeKey()
            val existing = cachedPlaceholderBitmap
            if (existing != null && cachedPlaceholderKey == key && !existing.isRecycled) {
                return existing
            }
            return synchronized(this) {
                val again = cachedPlaceholderBitmap
                if (again != null && cachedPlaceholderKey == key && !again.isRecycled) {
                    again
                } else {
                    createMusicNotePlaceholderBitmap(
                        sizePx = 256,
                        isDark = DspEngineController.placeholderIsDark,
                        accentArgb = DspEngineController.placeholderAccentArgb,
                        surfaceHoverArgb = DspEngineController.placeholderSurfaceHoverArgb,
                        cardBgArgb = DspEngineController.placeholderCardBgArgb,
                        lightPillArgb = DspEngineController.placeholderLightPillArgb,
                        surfaceElevatedArgb = DspEngineController.placeholderSurfaceElevatedArgb
                    ).also {
                        cachedPlaceholderKey = key
                        cachedPlaceholderBitmap = it
                    }
                }
            }
        }

    override fun supportsMimeType(mimeType: String): Boolean {
        return mimeType.startsWith("image/", ignoreCase = true) ||
            mimeType.startsWith("audio/", ignoreCase = true)
    }

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        return executor.submit(Callable {
            decodeDownsampledBitmap(data, targetMaxPx = 512) ?: placeholderBitmap
        })
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val targetUri = unwrapArtworkUri(uri)
        val key = targetUri?.toString().orEmpty()
        if (targetUri == null || key.isBlank() || key.startsWith("content://media/external/audio/albumart")) {
            return Futures.immediateFuture(placeholderBitmap)
        }
        synchronized(bitmapCache) {
            bitmapCache.get(key)?.let { return Futures.immediateFuture(it) }
            if (missingArtworkCache.get(key) == true) {
                return Futures.immediateFuture(placeholderBitmap)
            }
        }
        return executor.submit(Callable {
            val bitmap = extractEmbeddedBitmap(targetUri)
            synchronized(bitmapCache) {
                if (bitmap != null) {
                    bitmapCache.put(key, bitmap)
                } else {
                    missingArtworkCache.put(key, true)
                }
            }
            bitmap ?: placeholderBitmap
        })
    }

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap> {
        // Strictly ignore raw MediaStore albumart URIs; decode only embedded picture bytes
        // or our app-scoped sentinel URI, and always fall back to the Music Note placeholder.
        val embedded = metadata.artworkData
        if (embedded != null && embedded.isNotEmpty()) {
            return decodeBitmap(embedded)
        }
        val uri = metadata.artworkUri
        if (uri != null && isSentinelUri(uri)) {
            return loadBitmap(uri)
        }
        return Futures.immediateFuture(placeholderBitmap)
    }

    fun getCachedBitmap(uri: Uri): Bitmap? {
        val targetUri = unwrapArtworkUri(uri) ?: return null
        val key = targetUri.toString()
        if (key.isBlank()) return null
        return synchronized(bitmapCache) { bitmapCache.get(key) }
    }

    fun isKnownMissing(uri: Uri): Boolean {
        val targetUri = unwrapArtworkUri(uri) ?: return true
        val key = targetUri.toString()
        if (key.isBlank()) return true
        return synchronized(bitmapCache) { missingArtworkCache.get(key) == true }
    }

    internal fun isPlaceholderBitmap(bitmap: Bitmap): Boolean = bitmap === placeholderBitmap

    fun loadEmbeddedBitmapAsync(uri: Uri, onLoaded: (Bitmap?) -> Unit) {
        val targetUri = unwrapArtworkUri(uri)
        val key = targetUri?.toString().orEmpty()
        if (targetUri == null || key.isBlank() || key.startsWith("content://media/external/audio/albumart")) {
            onLoaded(null)
            return
        }
        synchronized(bitmapCache) {
            bitmapCache.get(key)?.let {
                onLoaded(it)
                return
            }
            if (missingArtworkCache.get(key) == true) {
                onLoaded(null)
                return
            }
        }
        try {
            executor.execute {
                val bitmap = extractEmbeddedBitmap(targetUri)
                synchronized(bitmapCache) {
                    if (bitmap != null) {
                        bitmapCache.put(key, bitmap)
                    } else {
                        missingArtworkCache.put(key, true)
                    }
                }
                onLoaded(bitmap)
            }
        } catch (t: Throwable) {
            Log.w("PlaybackService", "Failed scheduling embedded artwork load for $key", t)
            onLoaded(null)
        }
    }

    fun shutdown() {
        executor.shutdownNow()
        synchronized(bitmapCache) {
            bitmapCache.evictAll()
            missingArtworkCache.evictAll()
        }
    }

    private fun extractEmbeddedBitmap(uri: Uri): Bitmap? {
        val pic = com.example.music.ui.components.TrackArtworkLoader
            .extractEmbeddedPictureBytes(appContext, uri.toString()) ?: return null
        return decodeDownsampledBitmap(pic, targetMaxPx = 512)
    }

    private fun decodeDownsampledBitmap(bytes: ByteArray, targetMaxPx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var inSampleSize = 1
        val maxDim = maxOf(rawW, rawH)
        while (maxDim / (inSampleSize * 2) >= targetMaxPx) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    companion object {
        const val SENTINEL_SCHEME = "musicspeed"
        const val SENTINEL_AUTHORITY = "embedded"
        private const val SENTINEL_QUERY_TRACK = "track"

        fun buildSentinelArtworkUri(trackUri: String): Uri {
            return Uri.Builder()
                .scheme(SENTINEL_SCHEME)
                .authority(SENTINEL_AUTHORITY)
                .appendQueryParameter(SENTINEL_QUERY_TRACK, trackUri)
                .build()
        }

        fun isSentinelUri(uri: Uri): Boolean {
            return uri.scheme == SENTINEL_SCHEME && uri.host == SENTINEL_AUTHORITY
        }

        fun unwrapArtworkUri(uri: Uri): Uri? {
            if (!isSentinelUri(uri)) return uri
            val raw = uri.getQueryParameter(SENTINEL_QUERY_TRACK) ?: return null
            if (raw.isBlank()) return null
            return try {
                Uri.parse(raw)
            } catch (t: Throwable) {
                Log.w("PlaybackService", "Invalid sentinel artwork URI: $raw", t)
                null
            }
        }

        private fun withAlpha(color: Int, alpha: Float): Int {
            val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
            return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
        }

        fun createMusicNotePlaceholderBitmap(
            sizePx: Int = 256,
            isDark: Boolean = DspEngineController.placeholderIsDark,
            accentArgb: Int = DspEngineController.placeholderAccentArgb,
            surfaceHoverArgb: Int = DspEngineController.placeholderSurfaceHoverArgb,
            cardBgArgb: Int = DspEngineController.placeholderCardBgArgb,
            lightPillArgb: Int = DspEngineController.placeholderLightPillArgb,
            surfaceElevatedArgb: Int = DspEngineController.placeholderSurfaceElevatedArgb
        ): Bitmap {
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val s = sizePx.toFloat()

            // Sleek dark sheet-to-obsidian gradient matching our Full Player no-thumbnail backdrop
            val topTone = if (isDark) surfaceElevatedArgb else 0xFF151618.toInt()
            val bottomTone = 0xFF0A0A0A.toInt()
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, s,
                    topTone, bottomTone,
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, s, s, bgPaint)

            // Soft neutral glow behind centered white music note
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    s * 0.5f, s * 0.48f, s * 0.68f,
                    withAlpha(Color.WHITE, 0.06f),
                    Color.TRANSPARENT,
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(s * 0.5f, s * 0.48f, s * 0.68f, glowPaint)

            // Subtle neutral concentric disc & ring
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(Color.WHITE, 0.09f)
                style = Paint.Style.STROKE
                strokeWidth = s * 0.012f
            }
            canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.36f, ringPaint)

            val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(Color.WHITE, 0.06f)
                style = Paint.Style.FILL
            }
            canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.25f, discPaint)

            // Crisp rounded single white music note
            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(Color.WHITE, 0.92f)
                style = Paint.Style.FILL
            }
            val scale = s / 24f
            val notePath = Path().apply {
                addRoundRect(
                    RectF(12.2f * scale, 5.2f * scale, 14.3f * scale, 16.0f * scale),
                    0.9f * scale, 0.9f * scale, Path.Direction.CW
                )
                addRoundRect(
                    RectF(12.2f * scale, 5.2f * scale, 18.2f * scale, 8.2f * scale),
                    1.2f * scale, 1.2f * scale, Path.Direction.CW
                )
                addCircle(10.4f * scale, 15.8f * scale, 3.65f * scale, Path.Direction.CW)
            }
            canvas.drawPath(notePath, notePaint)

            // Subtle hairline border matching dark sheets
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(Color.WHITE, 0.08f)
                style = Paint.Style.STROKE
                strokeWidth = s * 0.014f
            }
            canvas.drawRect(0f, 0f, s, s, borderPaint)

            return bitmap
        }
    }
}

/**
 * Custom MediaNotification.Provider that guarantees every notification uses strictly
 * the active track's own embedded picture (explicitly clearing the large icon to null
 * when a track has no cover art, and discarding stale async loads on rapid track skips).
 */
@OptIn(UnstableApi::class)
internal class EmbeddedArtworkNotificationProvider(
    context: Context,
    private val embeddedLoader: EmbeddedTrackBitmapLoader
) : MediaNotification.Provider {

    private val appContext = context.applicationContext
    private val delegate = DefaultMediaNotificationProvider(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val artworkGeneration = AtomicLong(0L)
    @Volatile
    private var lastTrackKey: String? = null
    @Volatile
    private var latestNotification: Notification? = null
    @Volatile
    private var latestNotificationId: Int = 0
    @Volatile
    private var latestCallback: MediaNotification.Provider.Callback? = null
    @Volatile
    private var latestTrackUri: Uri? = null

    fun refreshPlaceholderIfActive() {
        mainHandler.post {
            val callback = latestCallback ?: return@post
            val currentNotif = latestNotification ?: return@post
            val notifId = latestNotificationId
            if (notifId == 0) return@post
            val uri = latestTrackUri
            if (uri != null && embeddedLoader.getCachedBitmap(uri) != null) return@post
            val updated = cloneWithLargeIcon(currentNotif, embeddedLoader.placeholderBitmap)
            latestNotification = updated
            callback.onNotificationChanged(MediaNotification(notifId, updated))
        }
    }

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback
    ): MediaNotification {
        latestCallback = onNotificationChangedCallback
        val base = delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            onNotificationChangedCallback
        )
        val currentItem = mediaSession.player.currentMediaItem
        val trackUri = currentItem?.localConfiguration?.uri
        latestTrackUri = trackUri
        val trackKey = trackUri?.toString()
        val generation = if (trackKey != lastTrackKey) {
            lastTrackKey = trackKey
            artworkGeneration.incrementAndGet()
        } else {
            artworkGeneration.get()
        }

        val placeholder = embeddedLoader.placeholderBitmap
        if (trackUri == null || trackKey.isNullOrBlank()) {
            val fallbackNotif = cloneWithLargeIcon(base.notification, placeholder)
            latestNotification = fallbackNotif
            latestNotificationId = base.notificationId
            return MediaNotification(base.notificationId, fallbackNotif)
        }

        val cached = embeddedLoader.getCachedBitmap(trackUri)
        if (cached != null) {
            val withArtwork = cloneWithLargeIcon(base.notification, cached)
            latestNotification = withArtwork
            latestNotificationId = base.notificationId
            return MediaNotification(base.notificationId, withArtwork)
        }

        // Immediately show the app's Music Note placeholder so SystemUI never retains
        // a previous or nearby song's cover art while checking this track's tags.
        val placeholderNotif = cloneWithLargeIcon(base.notification, placeholder)
        latestNotification = placeholderNotif
        latestNotificationId = base.notificationId

        if (!embeddedLoader.isKnownMissing(trackUri)) {
            embeddedLoader.loadEmbeddedBitmapAsync(trackUri) { loadedBitmap ->
                if (loadedBitmap != null) {
                    mainHandler.post {
                        if (artworkGeneration.get() == generation && lastTrackKey == trackKey) {
                            val currentNotif = latestNotification ?: base.notification
                            val currentId = if (latestNotificationId != 0) latestNotificationId else base.notificationId
                            val updated = cloneWithLargeIcon(currentNotif, loadedBitmap)
                            latestNotification = updated
                            onNotificationChangedCallback.onNotificationChanged(
                                MediaNotification(currentId, updated)
                            )
                        }
                    }
                }
            }
        }

        return MediaNotification(base.notificationId, placeholderNotif)
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: Bundle
    ): Boolean {
        return delegate.handleCustomCommand(session, action, extras)
    }

    private fun cloneWithLargeIcon(source: Notification, bitmap: Bitmap): Notification {
        try {
            source.extras?.remove(NotificationCompat.EXTRA_LARGE_ICON_BIG)
        } catch (t: Throwable) {
            Log.w("PlaybackService", "Could not strip EXTRA_LARGE_ICON_BIG from notification", t)
        }
        return try {
            val builder = Notification.Builder.recoverBuilder(appContext, source)
                .setLargeIcon(bitmap)
            builder.build()
        } catch (t: Throwable) {
            Log.w("PlaybackService", "recoverBuilder failed for notification large icon", t)
            @Suppress("DEPRECATION")
            source.largeIcon = bitmap
            source
        }
    }
}

/**
 * Tracks the sequence of actually-played media IDs so Previous in shuffle mode
 * steps back through real playback history while Next remains shuffled.
 */
internal class ShuffleHistoryTracker(private val maxEntries: Int = 200) {
    private val history = ArrayDeque<String>()
    private var lastObservedMediaId: String? = null
    private var pendingBackTargetId: String? = null

    fun onMediaItemTransition(newMediaId: String?) {
        val normalizedNew = newMediaId?.takeIf { it.isNotBlank() }
        val prev = lastObservedMediaId
        lastObservedMediaId = normalizedNew

        if (normalizedNew == null) {
            pendingBackTargetId = null
            return
        }
        val backTarget = pendingBackTargetId
        if (backTarget != null) {
            pendingBackTargetId = null
            if (normalizedNew == backTarget) {
                return
            }
        }
        if (prev != null && prev != normalizedNew) {
            if (history.lastOrNull() != prev) {
                history.addLast(prev)
                while (history.size > maxEntries) {
                    history.removeFirst()
                }
            }
        }
    }

    fun hasPrevious(
        currentMediaId: String?,
        itemCount: Int,
        mediaIdAt: (Int) -> String
    ): Boolean {
        if (itemCount <= 0 || history.isEmpty()) return false
        val presentIds = HashSet<String>(itemCount * 2)
        for (i in 0 until itemCount) {
            val id = mediaIdAt(i)
            if (id.isNotBlank()) presentIds.add(id)
        }
        for (idx in history.indices.reversed()) {
            val candidate = history[idx]
            if (candidate != currentMediaId && candidate in presentIds) {
                return true
            }
        }
        return false
    }

    fun popPreviousIndex(
        currentMediaId: String?,
        itemCount: Int,
        mediaIdAt: (Int) -> String
    ): Pair<Int, String>? {
        if (itemCount <= 0) return null
        val indexById = HashMap<String, Int>(itemCount * 2)
        for (i in 0 until itemCount) {
            val id = mediaIdAt(i)
            if (id.isNotBlank() && !indexById.containsKey(id)) {
                indexById[id] = i
            }
        }
        while (history.isNotEmpty()) {
            val candidate = history.removeLast()
            if (candidate == currentMediaId) continue
            val mapped = indexById[candidate]
            if (mapped != null) {
                pendingBackTargetId = candidate
                return mapped to candidate
            }
        }
        return null
    }

    fun removeMediaId(mediaId: String) {
        if (mediaId.isBlank()) return
        history.removeAll { it == mediaId }
        if (lastObservedMediaId == mediaId) {
            lastObservedMediaId = null
        }
        if (pendingBackTargetId == mediaId) {
            pendingBackTargetId = null
        }
    }

    @Synchronized
    fun snapshot(maxCount: Int = 30): List<String> {
        if (history.isEmpty() || maxCount <= 0) return emptyList()
        val take = history.size.coerceAtMost(maxCount)
        val out = ArrayList<String>(take)
        val start = history.size - take
        for (i in start until history.size) {
            out.add(history[i])
        }
        return out
    }

    @Synchronized
    fun restore(ids: List<String>) {
        history.clear()
        for (id in ids) {
            if (id.isNotBlank() && history.lastOrNull() != id) {
                history.addLast(id)
                while (history.size > maxEntries) {
                    history.removeFirst()
                }
            }
        }
        pendingBackTargetId = null
    }

    @Synchronized
    fun clear() {
        history.clear()
        lastObservedMediaId = null
        pendingBackTargetId = null
    }
}

/**
 * Deterministic ShuffleOrder backed by an explicit permutation array so ExoPlayer's
 * auto-advance, Next button, Play Next priority insertion, and Up Next Queue UI all
 * share the exact same single source of truth.
 */
@OptIn(UnstableApi::class)
internal class QueueShuffleOrder(order: IntArray) : ShuffleOrder {
    private val shuffled: IntArray = order.copyOf()
    private val indexInShuffled: IntArray = IntArray(shuffled.size).also { inv ->
        for (pos in shuffled.indices) {
            val itemIdx = shuffled[pos]
            if (itemIdx in inv.indices) {
                inv[itemIdx] = pos
            }
        }
    }

    fun toIntArray(): IntArray = shuffled.copyOf()

    override fun getLength(): Int = shuffled.size

    override fun getNextIndex(index: Int): Int {
        if (index !in indexInShuffled.indices) return C.INDEX_UNSET
        val pos = indexInShuffled[index] + 1
        return if (pos < shuffled.size) shuffled[pos] else C.INDEX_UNSET
    }

    override fun getPreviousIndex(index: Int): Int {
        if (index !in indexInShuffled.indices) return C.INDEX_UNSET
        val pos = indexInShuffled[index] - 1
        return if (pos >= 0) shuffled[pos] else C.INDEX_UNSET
    }

    override fun getLastIndex(): Int = if (shuffled.isEmpty()) C.INDEX_UNSET else shuffled.last()

    override fun getFirstIndex(): Int = if (shuffled.isEmpty()) C.INDEX_UNSET else shuffled.first()

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        if (insertionCount <= 0) return QueueShuffleOrder(shuffled)
        val result = IntArray(shuffled.size + insertionCount)
        var writePos = 0
        for (value in shuffled) {
            result[writePos++] = if (value >= insertionIndex) value + insertionCount else value
        }
        for (offset in 0 until insertionCount) {
            result[writePos++] = insertionIndex + offset
        }
        return QueueShuffleOrder(result)
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder {
        val count = (indexToExclusive - indexFrom).coerceAtLeast(0)
        if (count == 0) return QueueShuffleOrder(shuffled)
        val kept = ArrayList<Int>(maxOf(0, shuffled.size - count))
        for (value in shuffled) {
            when {
                value < indexFrom -> kept.add(value)
                value >= indexToExclusive -> kept.add(value - count)
            }
        }
        return QueueShuffleOrder(kept.toIntArray())
    }

    override fun cloneAndClear(): ShuffleOrder = QueueShuffleOrder(IntArray(0))
}

/**
 * Manages the active shuffle permutation for both ExoPlayer and the UI.
 */
internal class ShuffleOrderManager(
    private val random: kotlin.random.Random = kotlin.random.Random.Default
) {
    private val order = ArrayList<Int>()

    fun snapshot(): List<Int> = order.toList()

    fun toIntArray(): IntArray = order.toIntArray()

    fun size(): Int = order.size

    fun rebuild(itemCount: Int, currentIndex: Int): IntArray {
        order.clear()
        if (itemCount <= 0) return IntArray(0)
        val safeCurrent = currentIndex.coerceIn(0, itemCount - 1)
        val others = ArrayList<Int>(itemCount - 1)
        for (i in 0 until itemCount) {
            if (i != safeCurrent) others.add(i)
        }
        others.shuffle(random)
        order.add(safeCurrent)
        order.addAll(others)
        return order.toIntArray()
    }

    fun restore(savedOrder: List<Int>, itemCount: Int, currentIndex: Int): IntArray {
        if (itemCount <= 0) {
            order.clear()
            return IntArray(0)
        }
        val valid = savedOrder.size == itemCount &&
            savedOrder.all { it in 0 until itemCount } &&
            savedOrder.toSet().size == itemCount
        return if (valid) {
            order.clear()
            order.addAll(savedOrder)
            order.toIntArray()
        } else {
            rebuild(itemCount, currentIndex)
        }
    }

    fun ensureSize(itemCount: Int, currentIndex: Int): IntArray {
        if (itemCount <= 0) {
            order.clear()
            return IntArray(0)
        }
        val valid = order.size == itemCount &&
            order.all { it in 0 until itemCount } &&
            order.toSet().size == itemCount
        return if (valid) order.toIntArray() else rebuild(itemCount, currentIndex)
    }

    fun insertAndPlaceNext(insertIndex: Int, currentIndex: Int, newItemCount: Int): IntArray {
        val safeInsert = insertIndex.coerceIn(0, (newItemCount - 1).coerceAtLeast(0))
        if (order.size != newItemCount - 1) {
            rebuild(newItemCount, currentIndex)
            return placeNext(safeInsert, currentIndex, newItemCount)
        }
        for (i in order.indices) {
            if (order[i] >= safeInsert) {
                order[i] = order[i] + 1
            }
        }
        val adjustedCurrent = if (currentIndex >= safeInsert) currentIndex + 1 else currentIndex
        val currentPos = order.indexOf(adjustedCurrent)
        val targetPos = if (currentPos >= 0) (currentPos + 1).coerceAtMost(order.size) else order.size
        order.add(targetPos, safeInsert)
        return order.toIntArray()
    }

    fun insertAtEnd(insertIndex: Int, newItemCount: Int): IntArray {
        val safeInsert = insertIndex.coerceIn(0, (newItemCount - 1).coerceAtLeast(0))
        if (order.size != newItemCount - 1) {
            return rebuild(newItemCount, safeInsert)
        }
        for (i in order.indices) {
            if (order[i] >= safeInsert) {
                order[i] = order[i] + 1
            }
        }
        order.add(safeInsert)
        return order.toIntArray()
    }

    fun placeNext(targetIndex: Int, currentIndex: Int, itemCount: Int): IntArray {
        ensureSize(itemCount, currentIndex)
        if (targetIndex == currentIndex || targetIndex !in 0 until itemCount) {
            return order.toIntArray()
        }
        val existingPos = order.indexOf(targetIndex)
        if (existingPos >= 0) order.removeAt(existingPos)
        val currentPos = order.indexOf(currentIndex)
        val insertPos = if (currentPos >= 0) (currentPos + 1).coerceAtMost(order.size) else 0
        order.add(insertPos, targetIndex)
        return order.toIntArray()
    }

    fun moveDisplayItem(fromDisplayIdx: Int, toDisplayIdx: Int): IntArray {
        if (fromDisplayIdx !in order.indices || toDisplayIdx !in order.indices || fromDisplayIdx == toDisplayIdx) {
            return order.toIntArray()
        }
        val item = order.removeAt(fromDisplayIdx)
        order.add(toDisplayIdx, item)
        return order.toIntArray()
    }

    fun removeItem(removedIndex: Int, newItemCount: Int): IntArray {
        if (newItemCount <= 0) {
            order.clear()
            return IntArray(0)
        }
        order.removeAll { it == removedIndex }
        for (i in order.indices) {
            if (order[i] > removedIndex) {
                order[i] = order[i] - 1
            }
        }
        return ensureSize(newItemCount, 0)
    }

    fun remapOnMove(fromIndex: Int, toIndex: Int): IntArray {
        if (fromIndex == toIndex || order.isEmpty()) return order.toIntArray()
        for (i in order.indices) {
            val v = order[i]
            order[i] = when {
                v == fromIndex -> toIndex
                fromIndex < toIndex && v in (fromIndex + 1)..toIndex -> v - 1
                fromIndex > toIndex && v in toIndex until fromIndex -> v + 1
                else -> v
            }
        }
        return order.toIntArray()
    }

    fun clear() {
        order.clear()
    }
}

@OptIn(UnstableApi::class)
internal class ShuffleHistoryPlayer(
    player: Player,
    private val historyTracker: ShuffleHistoryTracker
) : ForwardingPlayer(player) {

    override fun getAvailableCommands(): Player.Commands {
        val base = super.getAvailableCommands()
        if (shuffleModeEnabled && mediaItemCount > 0) {
            return base.buildUpon()
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .build()
        }
        return base
    }

    override fun isCommandAvailable(command: Int): Boolean {
        if (shuffleModeEnabled && mediaItemCount > 0 &&
            (command == Player.COMMAND_SEEK_TO_PREVIOUS || command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        ) {
            return true
        }
        return super.isCommandAvailable(command)
    }

    override fun hasPreviousMediaItem(): Boolean {
        if (shuffleModeEnabled) {
            val curId = currentMediaItem?.mediaId
            if (historyTracker.hasPrevious(curId, mediaItemCount) { getMediaItemAt(it).mediaId }) {
                return true
            }
            return super.hasPreviousMediaItem()
        }
        return super.hasPreviousMediaItem()
    }

    override fun seekToPreviousMediaItem() {
        if (shuffleModeEnabled) {
            val curId = currentMediaItem?.mediaId
            val target = historyTracker.popPreviousIndex(curId, mediaItemCount) { getMediaItemAt(it).mediaId }
            if (target != null) {
                super.seekToDefaultPosition(target.first)
            } else if (super.hasPreviousMediaItem()) {
                super.seekToPreviousMediaItem()
            } else {
                super.seekTo(0L)
            }
            return
        }
        super.seekToPreviousMediaItem()
    }

    override fun seekToPrevious() {
        if (shuffleModeEnabled) {
            if (currentPosition > 3500L) {
                super.seekTo(0L)
            } else {
                seekToPreviousMediaItem()
            }
            return
        }
        super.seekToPrevious()
    }
}

private val TRUSTED_MEDIA_CONTROLLER_PACKAGES = setOf(
    "com.android.systemui",
    "com.android.bluetooth",
    "com.google.android.bluetooth",
    "com.google.android.projection.gearhead",
    "com.google.android.googlequicksearchbox",
    "com.google.android.wearable.media.sessions",
    "com.google.android.wearable.sysui",
    "com.android.car.media"
)

internal fun isTrustedExternalControllerPackage(
    callerPackage: String,
    callerUid: Int,
    ownPackage: String,
    ownUid: Int
): Boolean {
    if (callerUid == ownUid || callerUid == Process.SYSTEM_UID) return true
    if (callerPackage == ownPackage) return true
    return callerPackage in TRUSTED_MEDIA_CONTROLLER_PACKAGES
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var bitmapLoader: EmbeddedTrackBitmapLoader? = null
    private var notificationProvider: EmbeddedArtworkNotificationProvider? = null
    private var sleepTimerJob: Job? = null
    private var crossfadeMonitorJob: Job? = null
    private var crossfadeFadeInJob: Job? = null
    private var replayGainJob: Job? = null
    @Volatile
    private var currentReplayGainVolume: Float = 1f
    @Volatile
    private var sleepTimerEndOfTrackActive = false
    private val historyTracker = ShuffleHistoryTracker()
    private val shuffleOrderManager = ShuffleOrderManager()
    private var pendingShuffleOrder: IntArray? = null
    private lateinit var timePitchProcessor: NaturalTimePitchAudioProcessor
    private lateinit var equalizerProcessor: EqualizerAudioProcessor
    private lateinit var reverbProcessor: FreeverbAudioProcessor

    override fun onCreate() {
        super.onCreate()

        timePitchProcessor = NaturalTimePitchAudioProcessor().apply {
            // Downstream processor chain runs in float when supported; avoid triple stacked dither
            setDitherEnabled(false)
        }
        equalizerProcessor = EqualizerAudioProcessor().apply {
            setDitherEnabled(false)
        }
        reverbProcessor = FreeverbAudioProcessor().apply {
            setDitherEnabled(true)
        }

        // Persisted DSP settings are loaded asynchronously below on serviceScope to keep onCreate() non-blocking.

        @Suppress("DEPRECATION")
        val audioProcessorChain = object : DefaultAudioSink.AudioProcessorChain {
            private val processors = arrayOf<AudioProcessor>(
                timePitchProcessor,
                equalizerProcessor,
                reverbProcessor
            )
            override fun getAudioProcessors(): Array<AudioProcessor> = processors

            override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
                // Tempo and pitch are managed lock-free via DspEngineController;
                // never clobber user DSP state with ExoPlayer defaults.
                return playbackParameters
            }

            override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

            override fun getMediaDuration(playoutDuration: Long): Long {
                return timePitchProcessor.getMediaDuration(playoutDuration)
            }

            override fun getSkippedOutputFrameCount(): Long = 0L
        }

        // Fast low-latency 100–160 ms PCM buffer keeps track skips snappy while staying underrun-free.
        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            .setMinPcmBufferDurationUs(100_000)
            .setMaxPcmBufferDurationUs(160_000)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessorChain(audioProcessorChain)
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                    // Keep full 32-bit float headroom through timePitch -> EQ -> reverb on API 24+.
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(false)
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        // Optimized for local audio storage: tiny startup/rebuffer windows + 5s back-buffer for instant skips.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(5_000, 30_000, 100, 200)
            .setBackBuffer(5_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractorsFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, !DspEngineController.ignoreAudioFocus)
            .setHandleAudioBecomingNoisy(DspEngineController.pauseOnHeadsetUnplug)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exoPlayer = player

        DspEngineController.attachService(this, timePitchProcessor, equalizerProcessor, reverbProcessor)

        if (!DspEngineController.hasInitializedFromPrefs) {
            serviceScope.launch {
                val prefs = withContext(Dispatchers.IO) {
                    val repo = AppSettingsRepository.getInstance(applicationContext)
                    repo.ensureCleanDspDefaultsOnce()
                    repo.preferencesFlow.first()
                }
                applyLoadedPrefsOnce(prefs)
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val embeddedBitmapLoader = EmbeddedTrackBitmapLoader(applicationContext)
        bitmapLoader = embeddedBitmapLoader

        val provider = EmbeddedArtworkNotificationProvider(applicationContext, embeddedBitmapLoader)
        notificationProvider = provider
        setMediaNotificationProvider(provider)

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                historyTracker.onMediaItemTransition(mediaItem?.mediaId)
                refreshReplayGainForMediaItem(mediaItem)
                if (sleepTimerEndOfTrackActive &&
                    (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
                ) {
                    triggerEndOfTrackSleepTimer(player)
                }
                val cfSec = DspEngineController.crossfadeSeconds
                if (cfSec > 0 && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && player.playWhenReady) {
                    startCrossfadeFadeIn(player, cfSec)
                } else {
                    crossfadeFadeInJob?.cancel()
                    crossfadeFadeInJob = null
                    val targetVol = currentReplayGainVolume
                    if (kotlin.math.abs(player.volume - targetVol) > 0.002f) {
                        player.volume = targetVol
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    startOrStopCrossfadeMonitor()
                } else {
                    crossfadeMonitorJob?.cancel()
                    crossfadeMonitorJob = null
                    crossfadeFadeInJob?.cancel()
                    crossfadeFadeInJob = null
                    val targetVol = currentReplayGainVolume
                    if (kotlin.math.abs(player.volume - targetVol) > 0.002f) {
                        player.volume = targetVol
                    }
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                mediaSession?.let { updateCustomNotificationButtons(it, it.player) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                mediaSession?.let { updateCustomNotificationButtons(it, it.player) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (sleepTimerEndOfTrackActive && playbackState == Player.STATE_ENDED) {
                    triggerEndOfTrackSleepTimer(player)
                }
                if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) {
                    crossfadeFadeInJob?.cancel()
                    crossfadeFadeInJob = null
                    val targetVol = currentReplayGainVolume
                    if (kotlin.math.abs(player.volume - targetVol) > 0.002f) {
                        player.volume = targetVol
                    }
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (timeline.isEmpty) {
                    pendingShuffleOrder = null
                    historyTracker.clear()
                    shuffleOrderManager.clear()
                    DspEngineController.publishShuffleOrder(emptyList())
                    return
                }
                val pending = pendingShuffleOrder
                if (pending != null && pending.size == timeline.windowCount &&
                    player.mediaItemCount == pending.size
                ) {
                    pendingShuffleOrder = null
                    player.setShuffleOrder(QueueShuffleOrder(pending))
                }
            }
        })
        val sessionPlayer = ShuffleHistoryPlayer(player, historyTracker)
        val sessionCallback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val base = super.onConnect(session, controller)
                val sessionCommands = base.availableSessionCommands.buildUpon()
                    .add(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(base.availablePlayerCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                val activePlayer = session.player
                when (customCommand.customAction) {
                    ACTION_TOGGLE_SHUFFLE -> {
                        activePlayer.shuffleModeEnabled = !activePlayer.shuffleModeEnabled
                        updateCustomNotificationButtons(session, activePlayer)
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    ACTION_CYCLE_REPEAT -> {
                        val nextMode = when (activePlayer.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                        activePlayer.repeatMode = nextMode
                        updateCustomNotificationButtons(session, activePlayer)
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        val session = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(embeddedBitmapLoader)
            .setCallback(sessionCallback)
            .build()
        mediaSession = session
        updateCustomNotificationButtons(session, sessionPlayer)
        refreshReplayGainForMediaItem(player.currentMediaItem)
    }

    private fun refreshReplayGainForMediaItem(mediaItem: MediaItem?) {
        replayGainJob?.cancel()
        val uri = mediaItem?.localConfiguration?.uri
        if (uri == null) {
            currentReplayGainVolume = 1f
            return
        }
        replayGainJob = serviceScope.launch {
            val gain = withContext(Dispatchers.IO) {
                ReplayGainParser.readTrackVolumeMultiplier(applicationContext, uri)
            }
            currentReplayGainVolume = gain
            if (crossfadeFadeInJob?.isActive != true && crossfadeMonitorJob?.isActive != true) {
                runOnPlayerThread { player ->
                    if (kotlin.math.abs(player.volume - gain) > 0.002f) {
                        player.volume = gain
                    }
                }
            }
        }
    }

    private fun updateCustomNotificationButtons(session: MediaSession, player: Player) {
        try {
            val shuffleOn = player.shuffleModeEnabled
            val shuffleButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                .setDisplayName(if (shuffleOn) "Shuffle On" else "Shuffle Off")
                .setIconResId(if (shuffleOn) R.drawable.ic_notif_shuffle else R.drawable.ic_notif_shuffle_off)
                .setSessionCommand(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
                .build()

            val repeatIcon = when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> R.drawable.ic_notif_repeat_one
                Player.REPEAT_MODE_ALL -> R.drawable.ic_notif_repeat
                else -> R.drawable.ic_notif_repeat_off
            }
            val repeatLabel = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> "Repeat All"
                Player.REPEAT_MODE_ONE -> "Repeat One"
                else -> "Repeat Off"
            }
            val repeatButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                .setDisplayName(repeatLabel)
                .setIconResId(repeatIcon)
                .setSessionCommand(SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY))
                .build()

            session.setCustomLayout(ImmutableList.of(shuffleButton, repeatButton))
        } catch (t: Throwable) {
            Log.w(TAG, "Failed updating custom notification layout", t)
        }
    }

    private fun applyLoadedPrefsOnce(prefs: com.example.music.data.AppPreferences) {
        val shouldApply = synchronized(DspEngineController) {
            if (DspEngineController.hasInitializedFromPrefs) {
                false
            } else {
                DspEngineController.hasInitializedFromPrefs = true
                true
            }
        }
        if (shouldApply) {
            DspEngineController.updateQualityMode(prefs.dspQualityMode)
            DspEngineController.updatePreserveFormants(prefs.preserveFormants)
            DspEngineController.updateTempoAndPitch(
                prefs.globalTempoPercent,
                prefs.globalPitchSemitones,
                prefs.globalPitchCents
            )
            DspEngineController.updateReverb(
                enabled = prefs.globalReverbEnabled,
                preset = prefs.globalReverbPreset,
                wetMix = prefs.globalReverbWetMix,
                dryMix = prefs.globalReverbDryMix,
                roomSize = prefs.globalReverbRoomSize
            )
            DspEngineController.updateEqualizer(prefs.equalizer)
            DspEngineController.updateBackgroundPlaybackEnabled(prefs.backgroundPlaybackEnabled)
            DspEngineController.updatePauseOnHeadsetUnplug(prefs.pauseOnHeadsetUnplug)
            DspEngineController.updateIgnoreAudioFocus(prefs.ignoreAudioFocus)
            DspEngineController.updateCrossfadeSeconds(prefs.crossfadeSeconds)
            DspEngineController.snapAllTargetsImmediate()
        }
    }

    internal fun refreshNotificationPlaceholder() {
        notificationProvider?.refreshPlaceholderIfActive()
    }

    internal fun applyHeadsetUnplugPolicy(enabled: Boolean) {
        exoPlayer?.setHandleAudioBecomingNoisy(enabled)
    }

    internal fun applyAudioFocusPolicy(ignore: Boolean) {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        runOnPlayerThread { player ->
            player.setAudioAttributes(audioAttributes, !ignore)
        }
    }

    internal fun applyCrossfadePolicy(seconds: Int) {
        runOnPlayerThread { player ->
            if (seconds <= 0) {
                crossfadeMonitorJob?.cancel()
                crossfadeMonitorJob = null
                crossfadeFadeInJob?.cancel()
                crossfadeFadeInJob = null
                val targetVol = currentReplayGainVolume
                if (kotlin.math.abs(player.volume - targetVol) > 0.002f) {
                    player.volume = targetVol
                }
            } else {
                startOrStopCrossfadeMonitor()
            }
        }
    }

    private fun startOrStopCrossfadeMonitor() {
        val player = exoPlayer ?: return
        val cfSec = DspEngineController.crossfadeSeconds
        if (cfSec <= 0 || !player.isPlaying) {
            crossfadeMonitorJob?.cancel()
            crossfadeMonitorJob = null
            return
        }
        if (crossfadeMonitorJob?.isActive == true) return
        crossfadeMonitorJob = serviceScope.launch {
            while (isActive) {
                val p = exoPlayer ?: break
                val sec = DspEngineController.crossfadeSeconds
                if (sec <= 0 || !p.isPlaying) break
                val fadeInBusy = crossfadeFadeInJob?.isActive == true
                val baseGain = currentReplayGainVolume
                if (!fadeInBusy) {
                    val dur = p.duration
                    val pos = p.currentPosition
                    val canAdvance = p.repeatMode != Player.REPEAT_MODE_ONE && p.hasNextMediaItem()
                    if (dur > 2500L && pos >= 0L && canAdvance) {
                        val fadeOutMs = ((sec * 1000L) * 0.55f).toLong()
                            .coerceIn(300L, (dur / 3L).coerceAtLeast(300L))
                        val remaining = (dur - pos).coerceAtLeast(0L)
                        if (remaining in 0L..fadeOutMs) {
                            val frac = (remaining.toFloat() / fadeOutMs.toFloat()).coerceIn(0f, 1f)
                            val curved = kotlin.math.sin((frac * Math.PI / 2.0)).toFloat().coerceIn(0f, 1f)
                            p.volume = (curved * baseGain).coerceIn(0f, 1f)
                        } else if (kotlin.math.abs(p.volume - baseGain) > 0.002f) {
                            p.volume = baseGain
                        }
                    } else if (kotlin.math.abs(p.volume - baseGain) > 0.002f) {
                        p.volume = baseGain
                    }
                }
                delay(60L)
            }
        }
    }

    private fun startCrossfadeFadeIn(player: ExoPlayer, seconds: Int) {
        crossfadeFadeInJob?.cancel()
        val fadeInMs = ((seconds * 1000L) * 0.45f).toLong().coerceIn(250L, 4500L)
        crossfadeFadeInJob = serviceScope.launch {
            val steps = (fadeInMs / 45L).toInt().coerceAtLeast(4)
            for (step in 0..steps) {
                if (!isActive) break
                val baseGain = currentReplayGainVolume
                if (DspEngineController.crossfadeSeconds <= 0) {
                    player.volume = baseGain
                    break
                }
                val frac = (step.toFloat() / steps.toFloat()).coerceIn(0f, 1f)
                val curved = kotlin.math.sin((frac * Math.PI / 2.0)).toFloat().coerceIn(0.05f, 1f)
                player.volume = if (step == steps) baseGain else (curved * baseGain).coerceIn(0f, 1f)
                delay(45L)
            }
            player.volume = currentReplayGainVolume
        }
    }

    private fun triggerEndOfTrackSleepTimer(player: Player) {
        sleepTimerEndOfTrackActive = false
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        player.pause()
        DspEngineController.publishSleepTimer(0, 0)
        DspEngineController.notifySleepTimerFinished()
    }

    internal fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == DspEngineController.SLEEP_TIMER_END_OF_TRACK) {
            sleepTimerEndOfTrackActive = true
            DspEngineController.publishSleepTimer(0, DspEngineController.SLEEP_TIMER_END_OF_TRACK)
            return
        }
        sleepTimerEndOfTrackActive = false
        if (minutes <= 0) {
            DspEngineController.publishSleepTimer(0, 0)
            return
        }
        val totalSec = minutes * 60
        DspEngineController.publishSleepTimer(totalSec, minutes)
        sleepTimerJob = serviceScope.launch {
            var rem = totalSec
            while (rem > 0 && isActive) {
                delay(1000L)
                val player = mediaSession?.player ?: exoPlayer
                if (player?.isPlaying == true) {
                    rem--
                    DspEngineController.publishSleepTimer(rem, minutes)
                }
            }
            if (isActive) {
                val player = mediaSession?.player ?: exoPlayer
                player?.pause()
                DspEngineController.publishSleepTimer(0, 0)
                DspEngineController.notifySleepTimerFinished()
            }
        }
    }

    private fun runOnPlayerThread(block: (ExoPlayer) -> Unit) {
        val player = exoPlayer ?: return
        val looper = player.applicationLooper
        if (Looper.myLooper() == looper) {
            block(player)
        } else {
            Handler(looper).post {
                val active = exoPlayer ?: return@post
                block(active)
            }
        }
    }

    private fun applyShuffleOrderArray(arr: IntArray, deferUntilPlaylistChange: Boolean = false) {
        val snapshot = arr.copyOf()
        DspEngineController.publishShuffleOrder(snapshot.toList())
        if (exoPlayer == null) {
            pendingShuffleOrder = snapshot.takeIf { it.isNotEmpty() }
            return
        }
        runOnPlayerThread { player ->
            if (snapshot.isEmpty()) {
                pendingShuffleOrder = null
                val count = player.mediaItemCount
                if (count == 0) {
                    player.setShuffleOrder(QueueShuffleOrder(IntArray(0)))
                }
                return@runOnPlayerThread
            }
            if (deferUntilPlaylistChange || player.mediaItemCount != snapshot.size) {
                pendingShuffleOrder = snapshot
            } else {
                pendingShuffleOrder = null
                player.setShuffleOrder(QueueShuffleOrder(snapshot))
            }
        }
    }

    internal fun restoreShuffleOrder(
        savedOrder: List<Int>,
        itemCount: Int,
        currentIndex: Int,
        deferUntilPlaylistChange: Boolean = false
    ) {
        val arr = shuffleOrderManager.restore(savedOrder, itemCount, currentIndex)
        applyShuffleOrderArray(arr, deferUntilPlaylistChange)
    }

    internal fun rebuildShuffleOrder(
        itemCount: Int,
        currentIndex: Int,
        deferUntilPlaylistChange: Boolean = false
    ) {
        val arr = shuffleOrderManager.rebuild(itemCount, currentIndex)
        applyShuffleOrderArray(arr, deferUntilPlaylistChange)
    }

    internal fun ensureShuffleOrderSize(itemCount: Int, currentIndex: Int) {
        val arr = shuffleOrderManager.ensureSize(itemCount, currentIndex)
        applyShuffleOrderArray(arr)
    }

    internal fun placeIndexNextInShuffle(targetIndex: Int, currentIndex: Int, itemCount: Int) {
        val arr = shuffleOrderManager.insertAndPlaceNext(targetIndex, currentIndex, itemCount)
        applyShuffleOrderArray(arr)
    }

    internal fun moveExistingIndexNextInShuffle(targetIndex: Int, currentIndex: Int, itemCount: Int) {
        val arr = shuffleOrderManager.placeNext(targetIndex, currentIndex, itemCount)
        applyShuffleOrderArray(arr)
    }

    internal fun moveShuffleOrderDisplayItem(fromDisplayIdx: Int, toDisplayIdx: Int) {
        val arr = shuffleOrderManager.moveDisplayItem(fromDisplayIdx, toDisplayIdx)
        applyShuffleOrderArray(arr)
    }

    internal fun syncShuffleOrderOnAdd(insertAt: Int, currentIndex: Int, newCount: Int) {
        val arr = shuffleOrderManager.insertAtEnd(insertAt, newCount)
        applyShuffleOrderArray(arr)
    }

    internal fun syncShuffleOrderOnRemove(removedIndex: Int, newCount: Int) {
        val arr = shuffleOrderManager.removeItem(removedIndex, newCount)
        applyShuffleOrderArray(arr)
    }

    internal fun syncShuffleOrderOnMove(fromIndex: Int, toIndex: Int) {
        val arr = shuffleOrderManager.remapOnMove(fromIndex, toIndex)
        applyShuffleOrderArray(arr)
    }

    internal fun clearShuffleOrder() {
        shuffleOrderManager.clear()
        pendingShuffleOrder = null
        DspEngineController.publishShuffleOrder(emptyList())
        // Never pass a zero-length ShuffleOrder to ExoPlayer while mediaItemCount > 0,
        // because ExoPlayerImpl.setShuffleOrder asserts length == mediaSourceHolderSnapshots.size.
        runOnPlayerThread { player ->
            val count = player.mediaItemCount
            player.setShuffleOrder(QueueShuffleOrder(IntArray(count) { it }))
        }
    }

    internal fun removeFromShuffleHistory(mediaId: String) {
        historyTracker.removeMediaId(mediaId)
    }

    internal fun clearShuffleHistory() {
        historyTracker.clear()
    }

    internal fun getShuffleHistorySnapshot(maxCount: Int = 30): List<String> {
        return historyTracker.snapshot(maxCount)
    }

    internal fun restoreShuffleHistory(ids: List<String>) {
        if (ids.isNotEmpty()) {
            historyTracker.restore(ids)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val session = mediaSession ?: return null
        if (session.isMediaNotificationController(controllerInfo) ||
            session.isAutoCompanionController(controllerInfo) ||
            session.isAutomotiveController(controllerInfo)
        ) {
            return session
        }
        val allowed = isTrustedExternalControllerPackage(
            callerPackage = controllerInfo.packageName,
            callerUid = controllerInfo.uid,
            ownPackage = packageName,
            ownUid = Process.myUid()
        )
        return if (allowed) session else null
    }

    internal fun shutdownGracefully() {
        sleepTimerEndOfTrackActive = false
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        DspEngineController.clearPendingSleepTimer()
        DspEngineController.publishSleepTimer(0, 0)
        val player = mediaSession?.player ?: exoPlayer
        player?.pause()
        player?.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val keepRunning = DspEngineController.backgroundPlaybackEnabled
        if (!keepRunning || player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            shutdownGracefully()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        TrackArtworkLoader.trimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            ReplayGainParser.clearCache()
        }
    }

    override fun onDestroy() {
        sleepTimerEndOfTrackActive = false
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        crossfadeMonitorJob?.cancel()
        crossfadeMonitorJob = null
        crossfadeFadeInJob?.cancel()
        crossfadeFadeInJob = null
        replayGainJob?.cancel()
        replayGainJob = null
        DspEngineController.clearPendingSleepTimer()
        DspEngineController.publishSleepTimer(0, 0)
        serviceScope.cancel()
        DspEngineController.detachService()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        bitmapLoader?.shutdown()
        bitmapLoader = null
        exoPlayer = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PlaybackService"
        const val ACTION_TOGGLE_SHUFFLE = "com.example.music.ACTION_TOGGLE_SHUFFLE"
        const val ACTION_CYCLE_REPEAT = "com.example.music.ACTION_CYCLE_REPEAT"
    }
}
