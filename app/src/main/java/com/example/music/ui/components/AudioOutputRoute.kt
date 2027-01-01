package com.example.music.ui.components

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

enum class AudioOutputKind {
    SPEAKER,
    WIRED,
    BLUETOOTH
}

data class AudioOutputRoute(
    val kind: AudioOutputKind,
    val label: String
)

private fun resolveActiveOutputRoute(context: Context): AudioOutputRoute {
    return try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return AudioOutputRoute(AudioOutputKind.SPEAKER, "This phone")
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val bluetooth = devices.firstOrNull { d ->
            d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                d.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
        if (bluetooth != null) {
            val name = bluetooth.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() }
            return AudioOutputRoute(
                kind = AudioOutputKind.BLUETOOTH,
                label = name ?: "Bluetooth"
            )
        }
        val wired = devices.firstOrNull { d ->
            d.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        if (wired != null) {
            return AudioOutputRoute(AudioOutputKind.WIRED, "Wired audio")
        }
        AudioOutputRoute(AudioOutputKind.SPEAKER, "This phone")
    } catch (t: Throwable) {
        Log.w("AudioOutputRoute", "Unable to inspect active audio output device", t)
        AudioOutputRoute(AudioOutputKind.SPEAKER, "This phone")
    }
}

@Composable
fun rememberAudioOutputRoute(): AudioOutputRoute {
    val context = LocalContext.current
    var route by remember(context) { mutableStateOf(resolveActiveOutputRoute(context)) }

    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                route = resolveActiveOutputRoute(context)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                route = resolveActiveOutputRoute(context)
            }
        }
        try {
            am?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        } catch (t: Throwable) {
            Log.w("AudioOutputRoute", "Could not register audio device callback", t)
        }
        route = resolveActiveOutputRoute(context)
        onDispose {
            try {
                am?.unregisterAudioDeviceCallback(callback)
            } catch (_: Throwable) {
            }
        }
    }
    return route
}

/**
 * Opens Android's native media output switcher dialog when available,
 * gracefully falling back to the Volume panel or Bluetooth settings.
 */
fun openMediaOutputSwitcher(context: Context) {
    val candidates = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(
                Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
                    setPackage("com.android.systemui")
                    putExtra("com.android.systemui.action.EXTRA_PACKAGE_NAME", context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            add(
                Intent("android.media.action.MEDIA_OUTPUT").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(
                Intent(Settings.Panel.ACTION_VOLUME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
        add(
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    for (intent in candidates) {
        try {
            context.startActivity(intent)
            return
        } catch (_: Throwable) {
        }
    }
}
