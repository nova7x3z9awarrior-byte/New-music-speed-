package com.example.music.ui.screens

import java.util.Locale
import kotlin.math.abs

fun formatPitch(pitchSemitones: Float): String {
    val clean = if (abs(pitchSemitones) < 0.004f) 0f else pitchSemitones
    val prefix = if (clean > 0.004f) "+" else ""
    return prefix + String.format(Locale.US, "%.2f", clean)
}

fun formatCents(cents: Int): String {
    return when {
        cents > 0 -> "+$cents¢"
        cents < 0 -> "$cents¢"
        else -> "0¢"
    }
}

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", m, s)
}

fun formatTimeSec(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}
