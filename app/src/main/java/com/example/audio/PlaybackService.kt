package com.example.audio

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var currentFormantShiftSemitones: Float = 0f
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
        tp.setFormantShiftSemitones(currentFormantShiftSemitones)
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

    fun updateFormantShiftSemitones(semitones: Float) {
        currentFormantShiftSemitones = semitones.coerceIn(-12f, 12f)
        timePitchProcessor?.setFormantShiftSemitones(currentFormantShiftSemitones)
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

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private lateinit var timePitchProcessor: NaturalTimePitchAudioProcessor
    private lateinit var equalizerProcessor: EqualizerAudioProcessor
    private lateinit var reverbProcessor: FreeverbAudioProcessor
    private lateinit var limiterProcessor: MasteringLimiterAudioProcessor

    override fun onCreate() {
        super.onCreate()

        timePitchProcessor = NaturalTimePitchAudioProcessor()
        equalizerProcessor = EqualizerAudioProcessor()
        reverbProcessor = FreeverbAudioProcessor()
        // End-to-end 32-bit IEEE float pipeline (minSdk 24 supports PCM_FLOAT AudioTrack natively)
        limiterProcessor = MasteringLimiterAudioProcessor(outputFloat = true)

        @Suppress("DEPRECATION")
        val audioProcessorChain = object : DefaultAudioSink.AudioProcessorChain {
            private val processors = arrayOf<AudioProcessor>(
                timePitchProcessor,
                equalizerProcessor,
                reverbProcessor,
                limiterProcessor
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
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                limiterProcessor.setOutputFloat(true)
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessorChain(audioProcessorChain)
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                    .setEnableFloatOutput(true)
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
                synchronized(DspEngineController) {
                    if (!DspEngineController.hasInitializedFromPrefs) {
                        DspEngineController.hasInitializedFromPrefs = true
                        DspEngineController.updateQualityMode(prefs.dspQualityMode)
                        DspEngineController.updatePreserveFormants(prefs.preserveFormants)
                        DspEngineController.updateFormantShiftSemitones(prefs.globalFormantShiftSemitones)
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

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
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
        exoPlayer = null
        super.onDestroy()
    }
}
