package com.tribixbite.stoatally.composables.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.tribixbite.stoatally.R
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.accompanist.permissions.shouldShowRationale

/**
 * Permission gate shown before joining a voice channel.
 *
 * Fixes over the original (upstream) version:
 *
 * 1. Only the microphone is requested. Voice channels are audio-only (video
 *    publishing is a stub), but the original gate demanded CAMERA too --
 *    anyone who denied the camera, or whose device never surfaced a camera
 *    prompt, was trapped in a permanent "grant permission" loop because
 *    `allPermissionsGranted` could never become true.
 *    See https://github.com/tribixbite/stoatally/issues/2
 *
 * 2. The system permission dialog now actually appears on first join. The
 *    original code computed "fullyRevoked" as "denied with no rationale",
 *    which is ALSO how a never-requested permission reports itself -- so a
 *    fresh install was routed straight to app settings (where there is
 *    nothing to toggle for a permission that was never requested) instead of
 *    the system dialog. Endless loop. We track whether we have already
 *    launched the dialog ourselves (rememberSaveable, so it survives process
 *    death) to tell "never asked" (ask now) apart from "permanently denied"
 *    (offer app settings).
 */
@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun VoicePermissionSwitch(onCancel: () -> Unit, onPermissionGranted: @Composable () -> Unit) {
    val context = LocalContext.current

    // Microphone only: the call is audio-only, so camera must not gate joining.
    var permissionState = rememberMultiplePermissionsState(
        listOf(Manifest.permission.RECORD_AUDIO),
        onPermissionsResult = {}
    )

    var hasAsked by rememberSaveable { mutableStateOf(false) }

    if (permissionState.allPermissionsGranted) {
        onPermissionGranted()
    } else if (permissionState.shouldShowRationale || hasAsked) {
        // The user has seen the system dialog at least once (or the platform
        // says a rationale is warranted).
        //  - Denied once => shouldShowRationale is true => offer a retry.
        //  - Denied with "don't ask again" => no rationale, but we asked =>
        //    only app settings can fix it from here.
        val permanentlyDenied = !permissionState.shouldShowRationale
        ModalBottomSheet(
            onDismissRequest = onCancel,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetGesturesEnabled = false,
            dragHandle = {}
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp, vertical = 16.dp)
            ) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.voice_join_permission_rationale_heading),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.voice_join_permission_rationale_description),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.icn_mic_24dp),
                        contentDescription = null
                    )
                    Text(
                        text = stringResource(R.string.voice_join_permission_rationale_permission_mic),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = stringResource(R.string.voice_join_permission_rationale_assurance),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (permanentlyDenied) {
                            // Launch settings to allow the user to manually enable permissions
                            val intent =
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = "package:${context.packageName}".toUri()
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            context.startActivity(intent)
                        } else {
                            permissionState.launchMultiplePermissionRequest()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(
                            if (permanentlyDenied) {
                                R.string.voice_join_permission_rationale_cta_settings
                            } else {
                                R.string.voice_join_permission_rationale_cta_retry
                            }
                        )
                    )
                }
            }
        }
    } else {
        // First join attempt on this install: the permission was never
        // requested, so ask right away -- the system dialog appears.
        LaunchedEffect(Unit) {
            hasAsked = true
            permissionState.launchMultiplePermissionRequest()
        }
    }
}