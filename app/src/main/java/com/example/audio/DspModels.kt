package com.example.audio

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
        roomSize = 0.48f,
        damping = 0.52f,
        wetMix = 0.28f,
        dryMix = 0.90f,
        width = 0.80f
    ),
    HALL(
        label = "Hall",
        roomSize = 0.78f,
        damping = 0.35f,
        wetMix = 0.42f,
        dryMix = 0.84f,
        width = 1.0f
    ),
    PLATE(
        label = "Plate",
        roomSize = 0.65f,
        damping = 0.18f,
        wetMix = 0.36f,
        dryMix = 0.86f,
        width = 0.95f
    ),
    CATHEDRAL(
        label = "Cathedral",
        roomSize = 0.92f,
        damping = 0.24f,
        wetMix = 0.52f,
        dryMix = 0.78f,
        width = 1.0f
    );

    companion object {
        fun fromLabel(label: String): ReverbPreset =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: ROOM
    }
}

enum class DspQualityMode(val label: String, val subtitle: String) {
    SMOOTH_LOW_END(
        label = "Balanced (Low-End Smooth)",
        subtitle = "Phase-locked spectral stretching (75% overlap) for smooth, low-CPU playback"
    ),
    HIGH_PRECISION(
        label = "Studio High Precision",
        subtitle = "Ultra-dense 87.5% overlap spectral phase locking for maximum clarity"
    );

    companion object {
        fun fromName(name: String): DspQualityMode =
            entries.firstOrNull { it.name == name } ?: SMOOTH_LOW_END
    }
}
