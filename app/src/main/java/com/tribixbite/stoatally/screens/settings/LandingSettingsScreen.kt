package com.tribixbite.stoatally.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.api.STOAT_FILES
import com.tribixbite.stoatally.api.StoatAPI
import com.tribixbite.stoatally.composables.generic.IconPlaceholder
import com.tribixbite.stoatally.composables.generic.ListHeader
import com.tribixbite.stoatally.composables.generic.RadioItem
import com.tribixbite.stoatally.composables.generic.RemoteImage
import com.tribixbite.stoatally.core.model.schemas.ChannelType
import com.tribixbite.stoatally.persistence.KVStorage
import kotlinx.coroutines.launch

/**
 * Landing page setting (Settings → Landing page): choose where the app opens.
 *
 * "Use Home" (default) opens on the Home screen; "Use custom" opens on a
 * channel picked from the user's servers. The server and channel lists read
 * live from [StoatAPI]'s caches, so newly joined servers and channels show up
 * automatically without any code change.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandingSettingsScreen(navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val kv = remember { KVStorage(context) }

    var mode by remember { mutableStateOf<String?>(null) }
    var savedChannelId by remember { mutableStateOf<String?>(null) }
    var selectedServerId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        mode = kv.get("landing/mode") ?: "home"
        savedChannelId = kv.get("landing/channelId")
        // Pre-select the server that owns the saved landing channel.
        selectedServerId = savedChannelId?.let { StoatAPI.channelCache[it]?.server }
    }

    val servers = StoatAPI.serverCache.values
        .filter { it.id != null }
        .sortedBy { it.name?.lowercase() ?: "" }

    val serverChannels = selectedServerId?.let { sid ->
        StoatAPI.channelCache.values
            .filter { it.server == sid && it.id != null }
            .sortedBy { it.name?.lowercase() ?: "" }
    } ?: emptyList()

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text(text = stringResource(R.string.settings_landing_page)) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            painter = painterResource(R.drawable.icn_arrow_back_24dp),
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
            )
        },
    ) { pv ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pv)
                .verticalScroll(rememberScrollState())
        ) {
            RadioItem(
                selected = mode != "custom",
                onClick = {
                    mode = "home"
                    scope.launch { kv.set("landing/mode", "home") }
                },
                label = { Text(text = stringResource(R.string.settings_landing_use_home)) },
                description = { Text(text = stringResource(R.string.settings_landing_use_home_desc)) },
            )
            RadioItem(
                selected = mode == "custom",
                onClick = {
                    mode = "custom"
                    scope.launch { kv.set("landing/mode", "custom") }
                },
                label = { Text(text = stringResource(R.string.settings_landing_use_custom)) },
                description = { Text(text = stringResource(R.string.settings_landing_use_custom_desc)) },
            )

            if (mode == "custom") {
                // One-line summary of what the app will open on.
                val savedChannel = savedChannelId?.let { StoatAPI.channelCache[it] }
                val summary = savedChannel?.let { ch ->
                    val srvName = ch.server?.let { StoatAPI.serverCache[it]?.name }
                    val chName = ch.name ?: stringResource(R.string.unknown)
                    if (srvName != null) "$srvName › $chName" else chName
                }
                Text(
                    text = summary?.let { stringResource(R.string.settings_landing_current, it) }
                        ?: stringResource(R.string.settings_landing_not_set),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )

                ListHeader {
                    Text(text = stringResource(R.string.settings_landing_server))
                }
                if (servers.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_landing_no_servers),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                servers.forEach { srv ->
                    val srvId = srv.id!!
                    ListItem(
                        headlineContent = {
                            Text(text = srv.name ?: stringResource(R.string.unknown))
                        },
                        leadingContent = {
                            val icon = srv.icon?.id?.let { iconId ->
                                "$STOAT_FILES/icons/$iconId"
                            }
                            if (icon != null) {
                                RemoteImage(
                                    url = icon,
                                    allowAnimation = false,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape),
                                    description = srv.name ?: stringResource(R.string.unknown)
                                )
                            } else {
                                IconPlaceholder(
                                    name = srv.name ?: stringResource(R.string.unknown),
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                )
                            }
                        },
                        trailingContent = {
                            if (selectedServerId == srvId) {
                                Icon(
                                    painter = painterResource(R.drawable.icn_check_24dp),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedServerId = srvId },
                    )
                }

                if (selectedServerId != null) {
                    ListHeader {
                        Text(text = stringResource(R.string.settings_landing_channel))
                    }
                    if (serverChannels.isEmpty()) {
                        Text(
                            text = stringResource(R.string.settings_landing_no_channels),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    serverChannels.forEach { ch ->
                        val chId = ch.id!!
                        ListItem(
                            headlineContent = {
                                Text(text = ch.name ?: stringResource(R.string.unknown))
                            },
                            supportingContent = {
                                Text(
                                    text = when (ch.channelType) {
                                        ChannelType.VoiceChannel ->
                                            stringResource(R.string.settings_landing_type_voice)
                                        else ->
                                            stringResource(R.string.settings_landing_type_text)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            trailingContent = {
                                if (savedChannelId == chId) {
                                    Icon(
                                        painter = painterResource(R.drawable.icn_check_24dp),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    savedChannelId = chId
                                    scope.launch {
                                        kv.set("landing/mode", "custom")
                                        kv.set("landing/channelId", chId)
                                    }
                                },
                        )
                    }
                }
            }
        }
    }
}