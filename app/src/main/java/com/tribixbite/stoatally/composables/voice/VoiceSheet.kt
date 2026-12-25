package com.tribixbite.stoatally.composables.voice

import android.app.Activity
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.tribixbite.stoatally.services.OngoingCallService
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.api.StoatAPI
import com.tribixbite.stoatally.api.routes.misc.Root
import com.tribixbite.stoatally.api.routes.misc.getRootRoute
import com.tribixbite.stoatally.api.routes.voice.joinCall
import com.tribixbite.stoatally.composables.chat.displayNameInChannel
import com.tribixbite.stoatally.composables.generic.UserAvatar
import io.livekit.android.compose.local.RoomLocal
import io.livekit.android.room.track.LocalAudioTrackOptions
import com.tribixbite.stoatally.api.settings.LoadedSettings
import io.livekit.android.compose.local.RoomScope
import io.livekit.android.compose.state.rememberTracks
import io.livekit.android.compose.ui.VideoTrackView
import io.livekit.android.events.RoomEvent
import io.livekit.android.room.Room
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.screencapture.ScreenCaptureParams
import io.livekit.android.util.flow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

class VoiceSheetViewModel(private val state: SavedStateHandle) : ViewModel() {
    private val _channelId = mutableStateOf(state.get<String>("channelId") ?: "")
    var channelId: String
        get() = _channelId.value
        set(value) {
            _channelId.value = value
            state["channelId"] = value
        }

    var voiceLkNode by mutableStateOf("")
    private val _voiceToken = mutableStateOf(state.get<String>("voiceToken") ?: "")
    var voiceToken: String
        get() = _voiceToken.value
        private set(value) {
            _voiceToken.value = value
            state["voiceToken"] = value
        }

    var errorResource by mutableStateOf<Int?>(null)
        private set

    var isMuted by mutableStateOf(false)

    /**
     * Local deafen state (mirrors the web app's deafen button). Deafen silences
     * all incoming audio via RemoteAudioTrack volume and mutes the local mic;
     * [micWasOnBeforeDeafen] records the mic state so undeafen can restore it.
     */
    var isDeafened by mutableStateOf(false)
    var micWasOnBeforeDeafen by mutableStateOf(false)

    /**
     * Fetches a fresh LiveKit token for the current [channelId]. Returns the
     * token on success, or null if any step failed.
     *
     * Credentials from a previous join are cleared up front: this ViewModel (and
     * its SavedStateHandle) outlives the call UI, and letting RoomScope connect
     * with a reused stale token made rejoins fail until the app process was
     * killed (hang up -> rejoin bug).
     */
    suspend fun getVoiceToken(): String? {
        errorResource = null
        voiceLkNode = ""
        voiceToken = ""
        // Fresh call session: reset mute/deafen state so a previous call never
        // carries over into the next join (the web app resets per call).
        isMuted = false
        isDeafened = false
        micWasOnBeforeDeafen = false

        val root: Root
        try {
            root = getRootRoute()
        } catch (e: Exception) {
            logcat(LogPriority.ERROR) { "Could not get root route\n" + e.asLog() }
            errorResource = R.string.voice_error_generic
            return null
        }

        val lk = root.features.livekit

        if (lk == null) {
            logcat(LogPriority.ERROR) {
                IllegalStateException("LiveKit is not supported by this API version!").asLog()
            }
            errorResource = R.string.voice_error_not_supported
            return null
        }

        if (lk.nodes.isEmpty()) {
            logcat(LogPriority.ERROR) { IllegalStateException("No LiveKit nodes available!").asLog() }
            errorResource = R.string.voice_error_no_nodes
            return null
        }

        val node = lk.nodes.random()
        try {
            val joined = joinCall(channelId, node.name)
            voiceLkNode = joined.url
            voiceToken = joined.token
            return joined.token
        } catch (e: Exception) {
            logcat(LogPriority.ERROR) { "Could not get LiveKit token\n" + e.asLog() }
            errorResource = R.string.voice_error_generic
            return null
        }
    }
}

// ---------------------------------------------------------------------------
// Control handlers shared by the full sheet and the floating call card.
// ---------------------------------------------------------------------------

private fun toggleMicrophone(
    room: Room,
    scope: CoroutineScope,
    soundPlayer: VoiceSoundPlayer,
    viewModel: VoiceSheetViewModel,
) {
    viewModel.isMuted = !viewModel.isMuted
    val muted = viewModel.isMuted
    soundPlayer.play(if (muted) VoiceSound.MUTE else VoiceSound.UNMUTE)
    scope.launch {
        try {
            // Publication-level mute: silences the track AND updates
            // isMicrophoneEnabled so participant tiles stay in sync.
            room.localParticipant.setMicrophoneEnabled(!muted)
        } catch (e: Exception) {
            logcat(LogPriority.ERROR) {
                "setMicrophoneEnabled failed\n" + e.asLog()
            }
        }
    }
}

private fun toggleDeafen(
    room: Room,
    scope: CoroutineScope,
    soundPlayer: VoiceSoundPlayer,
    viewModel: VoiceSheetViewModel,
) {
    if (!viewModel.isDeafened) {
        soundPlayer.play(VoiceSound.DEAFEN)
        viewModel.micWasOnBeforeDeafen = room.localParticipant.isMicrophoneEnabled
        viewModel.isDeafened = true
        // Deafen silences every incoming audio track client-side and mutes the
        // local mic (Discord/web-style deafen).
        setRemoteAudioVolumes(room, 0.0)
        scope.launch {
            try {
                room.localParticipant.setMicrophoneEnabled(false)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR) {
                    "deafen mic mute failed\n" + e.asLog()
                }
            }
        }
    } else {
        soundPlayer.play(VoiceSound.UNDEAFEN)
        viewModel.isDeafened = false
        setRemoteAudioVolumes(room, 1.0)
        if (viewModel.micWasOnBeforeDeafen) {
            scope.launch {
                try {
                    room.localParticipant.setMicrophoneEnabled(true)
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR) {
                        "undeafen mic restore failed\n" + e.asLog()
                    }
                }
            }
        }
    }
}

private fun toggleCamera(room: Room, scope: CoroutineScope, cameraEnabled: Boolean) {
    scope.launch {
        try {
            // Real camera publish/unpublish (replaces the old dead placeholder).
            room.localParticipant.setCameraEnabled(!cameraEnabled)
        } catch (e: Exception) {
            logcat(LogPriority.ERROR) {
                "setCameraEnabled failed\n" + e.asLog()
            }
        }
    }
}

private fun setRemoteAudioVolumes(room: Room, volume: Double) {
    room.remoteParticipants.values.forEach { participant ->
        participant.audioTrackPublications.forEach { (_, track) ->
            (track as? RemoteAudioTrack)?.setVolume(volume)
        }
    }
}

// ---------------------------------------------------------------------------
// Action-bar buttons (web VoiceCallCardActions parity: filled icon buttons in
// one pill; mute/deafen turn red when active, camera/screen share turn primary
// when active).
// ---------------------------------------------------------------------------

@Composable
private fun MicControlButton(
    room: Room,
    scope: CoroutineScope,
    soundPlayer: VoiceSoundPlayer,
    viewModel: VoiceSheetViewModel,
) {
    IconButton(onClick = { toggleMicrophone(room, scope, soundPlayer, viewModel) }) {
        Icon(
            painter = painterResource(
                if (viewModel.isMuted) R.drawable.icn_mic_off_24dp
                else R.drawable.icn_mic_24dp
            ),
            contentDescription = stringResource(R.string.voice_toggle_mute),
            tint = if (viewModel.isMuted) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun DeafenControlButton(
    room: Room,
    scope: CoroutineScope,
    soundPlayer: VoiceSoundPlayer,
    viewModel: VoiceSheetViewModel,
) {
    IconButton(onClick = { toggleDeafen(room, scope, soundPlayer, viewModel) }) {
        Icon(
            painter = painterResource(
                if (viewModel.isDeafened) R.drawable.icn_headset_off_24dp
                else R.drawable.icn_headset_24dp
            ),
            contentDescription = stringResource(R.string.voice_toggle_deafen),
            tint = if (viewModel.isDeafened) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CameraControlButton(room: Room, scope: CoroutineScope, cameraEnabled: Boolean) {
    IconButton(onClick = { toggleCamera(room, scope, cameraEnabled) }) {
        Icon(
            painter = painterResource(
                if (cameraEnabled) R.drawable.icn_videocam_24dp
                else R.drawable.icn_videocam_off_24dp
            ),
            contentDescription = stringResource(R.string.voice_toggle_video),
            tint = if (cameraEnabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ScreenShareControlButton(isScreenShared: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(R.drawable.icn_screen_share_24dp),
            contentDescription = stringResource(R.string.voice_screen_share),
            tint = if (isScreenShared) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}

// Compact floating card shown while the call is minimized (web PiP parity).
// The LiveKit room lives in the parent VoiceSheet, so this never touches the
// connection: tapping the card expands the full sheet, the control row mirrors
// the web app's PiP actions, and the red button is the only way to end the
// call. Mirrors the web app's behavior, where a call keeps running while you
// browse.
@Composable
private fun FloatingCallCard(
    viewModel: VoiceSheetViewModel,
    room: Room,
    soundPlayer: VoiceSoundPlayer,
    onExpand: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cameraEnabled by remember(room) {
        room.localParticipant::isCameraEnabled.flow
    }.collectAsState(initial = false)
    val participants =
        StoatAPI.voiceStateCache[viewModel.channelId]?.participants ?: emptyList()

    Card(
        Modifier
            .padding(8.dp)
            .widthIn(min = 280.dp)
            .clickable { onExpand() }
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val connected = room.state == Room.State.CONNECTED
                Icon(
                    painter = painterResource(
                        when (room.state) {
                            Room.State.CONNECTED -> R.drawable.icn_wifi_tethering_24dp
                            Room.State.DISCONNECTED -> R.drawable.icn_wifi_tethering_error_24dp
                            else -> R.drawable.icn_sprint_24dp
                        }
                    ),
                    contentDescription = null,
                    tint = if (connected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                if (participants.isEmpty()) {
                    Text(
                        text = stringResource(R.string.voice_in_call),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    // Small avatar row (the web PiP card shows participant avatars)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        participants.take(4).forEach { participantState ->
                            val user = StoatAPI.userCache[participantState.id]
                            Box {
                                UserAvatar(
                                    username = displayNameInChannel(
                                        participantState.id,
                                        viewModel.channelId
                                    ),
                                    userId = participantState.id,
                                    avatar = user?.avatar,
                                    size = 28.dp,
                                )
                                if (!participantState.isPublishing) {
                                    Icon(
                                        painter = painterResource(R.drawable.icn_mic_off_24dp),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(12.dp)
                                            .align(Alignment.BottomEnd),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                        if (participants.size > 4) {
                            Text(
                                text = "+${participants.size - 4}",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MicControlButton(room, scope, soundPlayer, viewModel)
                DeafenControlButton(room, scope, soundPlayer, viewModel)
                CameraControlButton(room, scope, cameraEnabled)
                IconButton(onClick = onDisconnect) {
                    Icon(
                        painter = painterResource(R.drawable.icn_call_end_24dp__fill),
                        contentDescription = stringResource(R.string.voice_action_disconnect),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
fun VoiceSheet(
    channelId: String,
    onDisconnect: () -> Unit,
    minimized: Boolean = false,
    onExpand: () -> Unit = {},
    viewModel: VoiceSheetViewModel = viewModel()
) {
    // Connect only once with a token freshly fetched for THIS join. A stale
    // token cached in the activity-scoped ViewModel / SavedStateHandle must
    // never reach RoomScope: connecting with it and then reconnecting with the
    // fresh token collided with the server-side session and left the call
    // unjoinable until the app was force-closed (hang up -> rejoin bug).
    var connectedToken by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(channelId) {
        viewModel.channelId = channelId
        val freshToken = viewModel.getVoiceToken()
        if (freshToken != null) connectedToken = freshToken
    }

    RoomScope(
        url = viewModel.voiceLkNode,
        token = viewModel.voiceToken,
        audio = true,
        video = false,
        connect = connectedToken != null && viewModel.voiceToken == connectedToken,
    ) {
        val room = RoomLocal.current
        val trackRefs = rememberTracks()
        val scope = rememberCoroutineScope()
        val context = LocalContext.current

        // Apply the Voice & Video settings (noise suppression, echo
        // cancellation, auto gain control) to every track this room publishes.
        LaunchedEffect(room) {
            room.audioTrackCaptureDefaults = LocalAudioTrackOptions(
                noiseSuppression = LoadedSettings.voiceNoiseSuppression,
                echoCancellation = LoadedSettings.voiceEchoCancellation,
                autoGainControl = LoadedSettings.voiceAutoGainControl,
            )
        }

        // Bundled call sound effects (ported from upstream Stoat): join/leave,
        // mute/unmute, deafen/undeafen, stream start/end.
        val soundPlayer = remember { VoiceSoundPlayer(context.applicationContext) }
        DisposableEffect(room) {
            onDispose { soundPlayer.release() }
        }

        // Join sound plays once per voice session (not on reconnects); the leave
        // sound plays once when the call actually ends.
        var joinSoundPlayed by remember { mutableStateOf(false) }
        var leaveSoundPlayed by remember { mutableStateOf(false) }

        val cameraEnabled by remember(room) {
            room.localParticipant::isCameraEnabled.flow
        }.collectAsState(initial = false)
        val isScreenShared by remember(room) {
            room.localParticipant::isScreenShareEnabled.flow
        }.collectAsState(initial = false)

        // MediaProjection consent flow for screen sharing. The LiveKit SDK runs
        // its own ScreenCaptureService foreground service for the actual
        // projection (declared in the SDK's manifest, merged at build time).
        val screenCaptureLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                scope.launch {
                    try {
                        room.localParticipant.setScreenShareEnabled(
                            true,
                            ScreenCaptureParams(data)
                        )
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR) {
                            "Could not start screen share\n" + e.asLog()
                        }
                    }
                }
            } else {
                // No receiver in scope here, so use the standalone overload
                // that requires an explicit tag (logcat() is an Any extension).
                logcat("VoiceSheet", LogPriority.WARN) {
                    "Screen capture consent denied (resultCode ${result.resultCode})"
                }
            }
        }

        val onScreenShareClick: () -> Unit = {
            if (isScreenShared) {
                scope.launch {
                    try {
                        room.localParticipant.setScreenShareEnabled(false)
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR) {
                            "Could not stop screen share\n" + e.asLog()
                        }
                    }
                }
            } else {
                context.getSystemService(MediaProjectionManager::class.java)
                    ?.let { manager ->
                        screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
                    }
            }
        }

        val onDisconnectClicked: () -> Unit = {
            if (!leaveSoundPlayed) {
                leaveSoundPlayed = true
                soundPlayer.play(VoiceSound.USER_LEAVE)
            }
            room.disconnect()
            onDisconnect()
        }

        // Ongoing-call foreground service (port of upstream Stoat's
        // OngoingCallService): keeps the process and its network alive when the
        // user switches apps or locks the screen so the call doesn't drop.
        LaunchedEffect(room.state) {
            when (room.state) {
                Room.State.CONNECTED -> OngoingCallService.start(
                    context,
                    viewModel.channelId,
                    StoatAPI.channelCache[viewModel.channelId]?.name
                )
                Room.State.DISCONNECTED -> OngoingCallService.stop(context)
                else -> Unit
            }
        }
        DisposableEffect(room) {
            onDispose { OngoingCallService.stop(context) }
        }

        // Hang up / mute from the ongoing-call notification.
        LaunchedEffect(Unit) {
            OngoingCallService.hangupEvents.collect { onDisconnectClicked() }
        }
        LaunchedEffect(room) {
            OngoingCallService.muteEvents.collect {
                val next = !room.localParticipant.isMicrophoneEnabled
                scope.launch { room.localParticipant.setMicrophoneEnabled(next) }
                viewModel.isMuted = !next
            }
        }
        // Keep the notification's mute action icon in sync with the mic state.
        LaunchedEffect(viewModel.isMuted, room.state) {
            if (room.state == Room.State.CONNECTED) {
                OngoingCallService.updateMicMuted(context, viewModel.isMuted)
            }
        }

        // Room events -> call sounds + deafen enforcement on newly subscribed
        // tracks. Mirrors upstream VoiceCallManager's event wiring.
        LaunchedEffect(room) {
            room.events.events.collect { event ->
                when (event) {
                    is RoomEvent.ParticipantConnected ->
                        soundPlayer.play(VoiceSound.USER_JOIN)
                    is RoomEvent.ParticipantDisconnected ->
                        soundPlayer.play(VoiceSound.USER_LEAVE)
                    is RoomEvent.TrackSubscribed ->
                        if (viewModel.isDeafened) {
                            (event.track as? RemoteAudioTrack)?.setVolume(0.0)
                        }
                    is RoomEvent.TrackPublished ->
                        if (event.participant != room.localParticipant &&
                            event.publication.source == Track.Source.SCREEN_SHARE
                        ) {
                            soundPlayer.play(VoiceSound.STREAM_START)
                        }
                    is RoomEvent.TrackUnpublished ->
                        if (event.participant != room.localParticipant &&
                            event.publication.source == Track.Source.SCREEN_SHARE
                        ) {
                            soundPlayer.play(VoiceSound.STREAM_END)
                        }
                    else -> Unit
                }
            }
        }

        // Connection lifecycle: join sound on first CONNECTED (replaces the old
        // RingtoneManager default tone), leave sound on disconnect, and ensure
        // the mic is genuinely published AND the participant's
        // isMicrophoneEnabled flag is set on join. RoomScope's auto-capture can
        // leave that flag false, which made every tile render as muted even
        // while audio was flowing. Mirrors upstream VoiceCallManager, which
        // calls setMicrophoneEnabled(true) after connecting. Guarded so a
        // reconnect never unmutes a user who deliberately muted.
        LaunchedEffect(room, room.state) {
            when (room.state) {
                Room.State.CONNECTED -> {
                    if (!joinSoundPlayed) {
                        joinSoundPlayed = true
                        leaveSoundPlayed = false
                        soundPlayer.play(VoiceSound.USER_JOIN)
                    }
                    if (!viewModel.isMuted) {
                        try {
                            room.localParticipant.setMicrophoneEnabled(true)
                        } catch (e: Exception) {
                            logcat(LogPriority.ERROR) {
                                "setMicrophoneEnabled(true) on join failed\n" + e.asLog()
                            }
                        }
                    }
                }
                Room.State.DISCONNECTED -> {
                    if (joinSoundPlayed && !leaveSoundPlayed) {
                        leaveSoundPlayed = true
                        soundPlayer.play(VoiceSound.USER_LEAVE)
                    }
                }
                else -> Unit
            }
        }

        // Status line fades out 5s after connecting (web call card behavior).
        var statusVisible by remember { mutableStateOf(true) }
        LaunchedEffect(room.state) {
            if (room.state == Room.State.CONNECTED) {
                statusVisible = true
                delay(5_000)
                if (room.state == Room.State.CONNECTED) statusVisible = false
            } else {
                statusVisible = true
            }
        }

        if (minimized) {
            FloatingCallCard(
                viewModel = viewModel,
                room = room,
                soundPlayer = soundPlayer,
                onExpand = onExpand,
                onDisconnect = onDisconnectClicked,
            )
        } else {
            Card(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(8.dp)
            ) {
                Column {
                    LazyColumn(modifier = Modifier.animateContentSize()) {
                        val voiceStates = StoatAPI.voiceStateCache[viewModel.channelId]
                        items(voiceStates?.participants?.size ?: 0) { index ->
                            val participantState = voiceStates?.participants?.get(index)
                            participantState?.let { state ->
                                // Resolve this server-side voice state to the actual LiveKit
                                // participant so mic/camera/speaking state comes from the live
                                // WebRTC session. The server's voiceStateCache never learns about
                                // local mute state, which made every tile render as muted.
                                val lkParticipant: Participant? = room.remoteParticipants.values
                                    .firstOrNull { it.identity?.value == state.id }
                                    ?: room.localParticipant.takeIf { it.identity?.value == state.id }
                                val micEnabled = remember(lkParticipant) {
                                    lkParticipant?.let { it::isMicrophoneEnabled.flow }
                                }?.collectAsState(initial = state.isPublishing)?.value
                                    ?: state.isPublishing
                                val cameraEnabled = remember(lkParticipant) {
                                    lkParticipant?.let { it::isCameraEnabled.flow }
                                }?.collectAsState(initial = state.camera)?.value
                                    ?: state.camera
                                val isSpeaking = remember(lkParticipant) {
                                    lkParticipant?.let { it::isSpeaking.flow }
                                }?.collectAsState(initial = false)?.value ?: false
                                VoiceParticipant(
                                    state = state.copy(
                                        isPublishing = micEnabled,
                                        camera = cameraEnabled,
                                    ),
                                    channelId = viewModel.channelId,
                                    speaking = isSpeaking
                                )
                            }
                        }
                        items(trackRefs.size) { index ->
                            VideoTrackView(
                                trackReference = trackRefs[index],
                                modifier = Modifier.fillParentMaxHeight(0.5f)
                            )
                        }
                    }

                    AnimatedVisibility(viewModel.errorResource != null) {
                        viewModel.errorResource?.let { resId ->
                            Text(
                                text = stringResource(resId),
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = statusVisible,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        VoiceStatusRow(room.state)
                    }

                    // Action bar: pill of icon controls + separate red end-call
                    // button (mirrors web VoiceCallCardActions: mic, deafen,
                    // camera and screen share share one pill; end call sits
                    // apart as an error-colored button).
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(
                            8.dp,
                            Alignment.CenterHorizontally
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 12.dp, start = 8.dp, end = 8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(percent = 50),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(
                                    horizontal = 4.dp,
                                    vertical = 2.dp,
                                ),
                            ) {
                                MicControlButton(room, scope, soundPlayer, viewModel)
                                DeafenControlButton(room, scope, soundPlayer, viewModel)
                                CameraControlButton(room, scope, cameraEnabled)
                                ScreenShareControlButton(isScreenShared, onScreenShareClick)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(percent = 50),
                            color = MaterialTheme.colorScheme.error,
                        ) {
                            IconButton(onClick = onDisconnectClicked) {
                                Icon(
                                    painter = painterResource(R.drawable.icn_call_end_24dp__fill),
                                    contentDescription = stringResource(R.string.voice_action_disconnect),
                                    tint = MaterialTheme.colorScheme.onError,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceStatusRow(roomState: Room.State) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(
            8.dp,
            Alignment.CenterHorizontally
        ),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        CompositionLocalProvider(
            LocalContentColor provides when (roomState) {
                Room.State.CONNECTING, Room.State.RECONNECTING -> MaterialTheme.colorScheme.onSurfaceVariant
                Room.State.CONNECTED -> MaterialTheme.colorScheme.primary
                Room.State.DISCONNECTED -> MaterialTheme.colorScheme.error
            }
        ) {
            Icon(
                painter = painterResource(
                    when (roomState) {
                        Room.State.CONNECTING -> R.drawable.icn_sprint_24dp
                        Room.State.CONNECTED -> R.drawable.icn_wifi_tethering_24dp
                        Room.State.DISCONNECTED -> R.drawable.icn_wifi_tethering_error_24dp
                        Room.State.RECONNECTING -> R.drawable.icn_sprint_24dp
                    }
                ),
                contentDescription = null
            )
            Text(
                text = when (roomState) {
                    Room.State.CONNECTING -> stringResource(R.string.voice_status_connecting)
                    Room.State.CONNECTED -> stringResource(R.string.voice_status_connected)
                    Room.State.DISCONNECTED -> stringResource(R.string.voice_status_disconnected)
                    Room.State.RECONNECTING -> stringResource(R.string.voice_status_reconnecting)
                }
            )
        }
    }
}