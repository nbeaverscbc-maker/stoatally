package com.tribixbite.stoatally.composables.voice

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.api.StoatAPI
import com.tribixbite.stoatally.core.model.util.UserVoiceState
import com.tribixbite.stoatally.composables.chat.displayNameInChannel
import com.tribixbite.stoatally.composables.generic.UserAvatar

/**
 * A single participant tile in the full call sheet, styled after the web
 * client's ParticipantTile: circular avatar with the display name centred
 * underneath and state badges overlaid on / below the avatar, plus the
 * pulsing ring while speaking.
 */
@Composable
fun VoiceParticipant(
    state: UserVoiceState,
    channelId: String,
    speaking: Boolean,
    modifier: Modifier = Modifier
) {
    val user = StoatAPI.userCache[state.id]
    val name = displayNameInChannel(state.id, channelId)

    // Pulsing green border when speaking
    val speakingTransition = rememberInfiniteTransition(label = "speaking")
    val speakingAlpha by speakingTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speakingAlpha"
    )
    val borderColor by animateColorAsState(
        targetValue = if (speaking) Color.Green.copy(alpha = speakingAlpha)
        else Color.Transparent,
        label = "borderColor"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .border(2.dp, borderColor, CircleShape)
                .padding(2.dp)
        ) {
            UserAvatar(
                username = name,
                userId = state.id,
                allowAnimation = speaking,
                avatar = user?.avatar,
                size = 48.dp,
            )
            if (!state.isPublishing) {
                Icon(
                    painter = painterResource(R.drawable.icn_mic_off_24dp),
                    contentDescription = stringResource(R.string.voice_muted),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .size(14.dp)
                        .align(Alignment.BottomEnd),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!state.isReceiving || state.camera || state.screensharing) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                if (!state.isReceiving) {
                    Icon(
                        painter = painterResource(R.drawable.icn_headset_off_24dp),
                        contentDescription = stringResource(R.string.voice_deafened),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (state.camera) {
                    Icon(
                        painter = painterResource(R.drawable.icn_videocam_24dp),
                        contentDescription = stringResource(R.string.voice_camera_on),
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (state.screensharing) {
                    Icon(
                        painter = painterResource(R.drawable.icn_screen_share_24dp),
                        contentDescription = stringResource(R.string.voice_screen_sharing),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}