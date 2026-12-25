package com.tribixbite.stoatally.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.api.settings.LoadedSettings
import com.tribixbite.stoatally.persistence.KVStorage
import kotlinx.coroutines.launch

/**
 * Voice & Video settings (parity with the web client's Voice settings page).
 *
 * The web page also offers device pickers and input/output volume sliders;
 * on Android those are managed by the OS (audio routing and system volume),
 * so what's here is the part that actually changes call behavior: the WebRTC
 * audio-processing toggles applied to every LiveKit room on join.
 */
@Composable
fun VoiceVideoSettingsScreen(navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val kv = remember { KVStorage(context) }

    LaunchedEffect(Unit) {
        LoadedSettings.voiceNoiseSuppression = kv.getBoolean("voice/noiseSuppression") ?: true
        LoadedSettings.voiceEchoCancellation = kv.getBoolean("voice/echoCancellation") ?: true
        LoadedSettings.voiceAutoGainControl = kv.getBoolean("voice/autoGainControl") ?: true
    }

    Scaffold {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_voice_video),
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(modifier = Modifier.height(12.dp))

            VoiceToggleRow(
                title = stringResource(R.string.settings_voice_noise_suppression),
                checked = LoadedSettings.voiceNoiseSuppression,
                onChange = { v ->
                    LoadedSettings.voiceNoiseSuppression = v
                    scope.launch { kv.set("voice/noiseSuppression", v) }
                },
            )
            VoiceToggleRow(
                title = stringResource(R.string.settings_voice_echo_cancellation),
                checked = LoadedSettings.voiceEchoCancellation,
                onChange = { v ->
                    LoadedSettings.voiceEchoCancellation = v
                    scope.launch { kv.set("voice/echoCancellation", v) }
                },
            )
            VoiceToggleRow(
                title = stringResource(R.string.settings_voice_auto_gain),
                checked = LoadedSettings.voiceAutoGainControl,
                onChange = { v ->
                    LoadedSettings.voiceAutoGainControl = v
                    scope.launch { kv.set("voice/autoGainControl", v) }
                },
            )

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.settings_voice_device_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VoiceToggleRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
        )
    }
}