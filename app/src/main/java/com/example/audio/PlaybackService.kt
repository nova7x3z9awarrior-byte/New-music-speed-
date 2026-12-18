package com.example.audio

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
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
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.data.AppSettingsRepository
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors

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
    var currentQualityMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END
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
        tp.setTempo((currentTempoPercent / 100f).coerceIn(0.25f, 2.0f))
        tp.setPitchSemitones(currentPitchSemitones)
        tp.setQualityMode(currentQualityMode)
        tp.setPreserveFormants(currentPreserveFormants)
        eq.setSettings(currentEqualizerSettings)
        rv.setReverb(
            enabled = currentReverbEnabled,
            preset = currentReverbPreset,
            wetMix = currentReverbWetMix,
            dryMix = currentReverbDryMix,
            roomSize = currentReverbRoomSize
        )
        service.applyHeadsetUnplugPolicy(pauseOnHeadsetUnplug)
    }

    internal fun detachService() {
        serviceInstance = null
        timePitchProcessor = null
        equalizerProcessor = null
        reverbProcessor = null
    }

    fun updateTempoAndPitch(tempoPercent: Float, pitchSemitones: Float) {
        currentTempoPercent = tempoPercent.coerceIn(25f, 200f)
        currentPitchSemitones = pitchSemitones.coerceIn(-12f, 12f)
        timePitchProcessor?.let {
            it.setTempo(currentTempoPercent / 100f)
            it.setPitchSemitones(currentPitchSemitones)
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
            enabled = enabled,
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

    fun stopAndShutdownIfActive() {
        val service = serviceInstance ?: return
        service.shutdownGracefully()
    }
}

/**
 * Loads notification/session artwork strictly from each track's own embedded picture tags.
 * Tracks without embedded artwork return no artwork so Android MediaStore's shared album_id
 * cache never leaks random cover images into the notification shade.
 */
@OptIn(UnstableApi::class)
internal class EmbeddedTrackBitmapLoader(context: Context) : BitmapLoader {

    private val appContext = context.applicationContext
    private val executor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val bitmapCache = LruCache<String, Bitmap>(8)
    private val missingArtworkCache = LruCache<String, Boolean>(64)

    override fun supportsMimeType(mimeType: String): Boolean {
        return mimeType.startsWith("image/", ignoreCase = true) ||
            mimeType.startsWith("audio/", ignoreCase = true)
    }

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        return executor.submit(Callable {
            decodeDownsampledBitmap(data, targetMaxPx = 512)
                ?: throw IllegalArgumentException("Unable to decode artwork bytes")
        })
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val key = uri.toString()
        if (key.isBlank() || key.startsWith("content://media/external/audio/albumart")) {
            return Futures.immediateFailedFuture(NoSuchElementException("Ignoring shared MediaStore albumart URI"))
        }
        synchronized(bitmapCache) {
            bitmapCache.get(key)?.let { return Futures.immediateFuture(it) }
            if (missingArtworkCache.get(key) == true) {
                return Futures.immediateFailedFuture(NoSuchElementException("No embedded artwork"))
            }
        }
        return executor.submit(Callable {
            val bitmap = extractEmbeddedBitmap(uri)
                ?: run {
                    synchronized(bitmapCache) { missingArtworkCache.put(key, true) }
                    throw NoSuchElementException("No embedded artwork for $key")
                }
            synchronized(bitmapCache) { bitmapCache.put(key, bitmap) }
            bitmap
        })
    }

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? {
        val embedded = metadata.artworkData
        if (embedded != null && embedded.isNotEmpty()) {
            return decodeBitmap(embedded)
        }
        val uri = metadata.artworkUri ?: return null
        val key = uri.toString()
        if (key.isBlank() || key.startsWith("content://media/external/audio/albumart")) {
            return null
        }
        synchronized(bitmapCache) {
            bitmapCache.get(key)?.let { return Futures.immediateFuture(it) }
            if (missingArtworkCache.get(key) == true) return null
        }
        return loadBitmap(uri)
    }

    fun shutdown() {
        executor.shutdownNow()
        synchronized(bitmapCache) {
            bitmapCache.evictAll()
            missingArtworkCache.evictAll()
        }
    }

    private fun extractEmbeddedBitmap(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && uri.path != null) {
                val file = File(uri.path!!)
                if (!file.exists() || !file.canRead()) return null
                retriever.setDataSource(file.absolutePath)
            } else {
                retriever.setDataSource(appContext, uri)
            }
            val pic = retriever.embeddedPicture ?: return null
            if (pic.isEmpty()) return null
            decodeDownsampledBitmap(pic, targetMaxPx = 512)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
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
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var bitmapLoader: EmbeddedTrackBitmapLoader? = null
    private lateinit var timePitchProcessor: NaturalTimePitchAudioProcessor
    private lateinit var equalizerProcessor: EqualizerAudioProcessor
    private lateinit var reverbProcessor: FreeverbAudioProcessor

    override fun onCreate() {
        super.onCreate()

        timePitchProcessor = NaturalTimePitchAudioProcessor()
        equalizerProcessor = EqualizerAudioProcessor()
        reverbProcessor = FreeverbAudioProcessor()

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

        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            .setMinPcmBufferDurationUs(90_000)
            .setMaxPcmBufferDurationUs(140_000)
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
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(false)
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 500, 1_500)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractorsFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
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
                    DspEngineController.updateTempoAndPitch(prefs.globalTempoPercent, prefs.globalPitchSemitones)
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
                }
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

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(embeddedBitmapLoader)
            .build()
    }

    internal fun applyHeadsetUnplugPolicy(enabled: Boolean) {
        exoPlayer?.setHandleAudioBecomingNoisy(enabled)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    internal fun shutdownGracefully() {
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

    override fun onDestroy() {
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
}
