package com.example.music.audio

enum class ReverbPreset(
    val label: String,
    val roomSize: Float,
    val damping: Float,
    val wetMix: Float,
    val dryMix: Float,
    val width: Float
) {
    ROOM(
        label = "Room",
        roomSize = 0.44f,
        damping = 0.48f,
        wetMix = 0.27f,
        dryMix = 0.92f,
        width = 0.85f
    ),
    HALL(
        label = "Hall",
        roomSize = 0.76f,
        damping = 0.34f,
        wetMix = 0.40f,
        dryMix = 0.86f,
        width = 1.0f
    ),
    PLATE(
        label = "Plate",
        roomSize = 0.64f,
        damping = 0.16f,
        wetMix = 0.35f,
        dryMix = 0.88f,
        width = 0.96f
    ),
    CATHEDRAL(
        label = "Cathedral",
        roomSize = 0.90f,
        damping = 0.22f,
        wetMix = 0.48f,
        dryMix = 0.82f,
        width = 1.0f
    );

    companion object {
        fun fromLabel(label: String): ReverbPreset =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: ROOM
    }
}

enum class DspQualityMode(val label: String, val subtitle: String, val shortLabel: String) {
    SMOOTH_LOW_END(
        label = "Rubber Band R3 Light",
        subtitle = "Short-window R3 finer engine — lower CPU usage, smooth real-time stretching",
        shortLabel = "R3 Light"
    ),
    HIGH_PRECISION(
        label = "Rubber Band R3 Studio",
        subtitle = "Standard-window R3 finer engine — highest fidelity for vocals & polyphonic music",
        shortLabel = "R3 Studio"
    ),
    R2_CRISP(
        label = "Rubber Band R2 Crisp",
        subtitle = "Faster R2 engine with crisp transient locking for sharp drums & percussion",
        shortLabel = "R2 Crisp"
    );

    companion object {
        fun fromName(name: String): DspQualityMode =
            entries.firstOrNull { it.name == name } ?: HIGH_PRECISION
    }
}

enum class QuickEffectPreset(
    val label: String,
    val tempoPercent: Float,
    val pitchSemitones: Float,
    val reverbEnabled: Boolean,
    val reverbPreset: ReverbPreset,
    val reverbWetMix: Float,
    val reverbDryMix: Float,
    val reverbRoomSize: Float
) {
    DEFAULT(
        label = "Default",
        tempoPercent = 100f,
        pitchSemitones = 0f,
        reverbEnabled = false,
        reverbPreset = ReverbPreset.ROOM,
        reverbWetMix = ReverbPreset.ROOM.wetMix,
        reverbDryMix = ReverbPreset.ROOM.dryMix,
        reverbRoomSize = ReverbPreset.ROOM.roomSize
    ),
    SLOWED_REVERB(
        label = "Slowed + Reverb",
        tempoPercent = 89f,
        pitchSemitones = -1.5f,
        reverbEnabled = true,
        reverbPreset = ReverbPreset.HALL,
        reverbWetMix = 0.30f,
        reverbDryMix = 0.90f,
        reverbRoomSize = 0.62f
    ),
    NIGHTCORE(
        label = "Nightcore",
        tempoPercent = 116f,
        pitchSemitones = 2.0f,
        reverbEnabled = false,
        reverbPreset = ReverbPreset.PLATE,
        reverbWetMix = ReverbPreset.PLATE.wetMix,
        reverbDryMix = ReverbPreset.PLATE.dryMix,
        reverbRoomSize = ReverbPreset.PLATE.roomSize
    ),
    VOCAL_PRACTICE(
        label = "Vocal Practice",
        tempoPercent = 85f,
        pitchSemitones = 0f,
        reverbEnabled = false,
        reverbPreset = ReverbPreset.ROOM,
        reverbWetMix = 0.16f,
        reverbDryMix = 0.96f,
        reverbRoomSize = 0.35f
    ),
    DEEP_CHILL(
        label = "Deep Chill",
        tempoPercent = 84f,
        pitchSemitones = -2.0f,
        reverbEnabled = true,
        reverbPreset = ReverbPreset.CATHEDRAL,
        reverbWetMix = 0.36f,
        reverbDryMix = 0.88f,
        reverbRoomSize = 0.72f
    )
}

enum class EqPreset(
    val label: String,
    val bandGainsDb: List<Float>,
    val bassBoostDb: Float
) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f), 0f),
    BASS_BOOST("Bass Boost", listOf(5.5f, 3.0f, 0f, 0.5f, 1.0f), 5.0f),
    VOCAL_CLARITY("Vocal Clear", listOf(-2.0f, -0.5f, 3.0f, 4.5f, 2.0f), 0f),
    WARM_ACOUSTIC("Acoustic", listOf(3.0f, 1.5f, 0.5f, 2.5f, 3.0f), 1.5f),
    POP_PUNCH("Pop Punch", listOf(3.5f, 1.5f, -1.0f, 2.5f, 4.0f), 2.5f),
    ROCK("Rock", listOf(4.5f, 2.0f, -1.5f, 2.5f, 4.5f), 3.0f)
}

data class EqualizerSettings(
    val enabled: Boolean = false,
    val bandGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val bassBoostDb: Float = 0f,
    val preampDb: Float = 0f
) {
    fun normalizedBands(): List<Float> {
        return List(5) { idx -> (bandGainsDb.getOrNull(idx) ?: 0f).coerceIn(-12f, 12f) }
    }
}
