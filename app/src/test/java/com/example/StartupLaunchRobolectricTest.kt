package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ApplicationProvider
import com.example.music.audio.EqualizerSettings
import com.example.music.audio.FreeverbAudioProcessor
import com.example.music.audio.PlaybackService
import com.example.music.audio.ReverbPreset
import com.example.music.data.AppSettingsRepository
import com.example.music.data.AudioTrackItem
import com.example.music.data.RepeatModeState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupLaunchRobolectricTest {

    private var serviceController: ServiceController<PlaybackService>? = null

    private val serviceBinderRule = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val controller = Robolectric.buildService(PlaybackService::class.java).create()
            serviceController = controller
            val service = controller.get()
            val binder = service.onBind(Intent(MediaSessionService.SERVICE_INTERFACE))
            val component = ComponentName(app, PlaybackService::class.java)
            shadowOf(app).setComponentNameAndServiceForBindService(component, binder)
        }

        override fun after() {
            serviceController?.destroy()
            serviceController = null
        }
    }

    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(serviceBinderRule).around(composeRule)

    @Test
    fun `main activity launches and renders library and mini dock and drawer without crashing`() {
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_songs").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_playlists").assertIsDisplayed()

        composeRule.onNodeWithTag("drawer_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("side_drawer").assertIsDisplayed()
    }

    @Test
    fun `freeverb processor snapTargetsImmediate before configure and after reset never throws`() {
        val processor = FreeverbAudioProcessor()
        for (preset in ReverbPreset.entries) {
            processor.setReverb(enabled = true, preset = preset)
            processor.snapTargetsImmediate()
        }
        processor.configure(AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()
        processor.reset()
        for (preset in ReverbPreset.entries) {
            processor.setReverb(enabled = true, preset = preset)
            processor.snapTargetsImmediate()
        }
    }

    @Test
    fun `restored session cold start does not crash`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AppSettingsRepository.getInstance(context)
        runBlocking {
            val savedTrack = AudioTrackItem(
                id = "imp_restore_1",
                title = "Restored Song",
                artist = "Artist",
                album = "Album",
                folderName = "Music",
                uri = "content://media/external/audio/media/99999",
                durationMs = 180_000L,
                isImported = true
            )
            repo.saveImportedTracks(listOf(savedTrack))
            repo.saveGlobalDsp(
                tempoPercent = 92f,
                pitchSemitones = -1.5f,
                reverbEnabled = true,
                reverbPreset = ReverbPreset.HALL,
                equalizer = EqualizerSettings(enabled = true)
            )
            repo.savePlaybackSession(
                trackId = savedTrack.id,
                trackUri = savedTrack.uri,
                positionMs = 30_000L,
                queueIds = listOf(savedTrack.id),
                isCustomQueue = true,
                repeatMode = RepeatModeState.ALL,
                shuffleEnabled = false
            )
        }

        val activityController = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(activityController.get())
        activityController.pause().stop().destroy()
    }
}
