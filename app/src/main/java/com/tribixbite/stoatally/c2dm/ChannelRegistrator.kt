package com.tribixbite.stoatally.c2dm

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.content.ContextCompat.getSystemService
import com.tribixbite.stoatally.R

/**
 * Registers Android notification channels and groups.
 *
 * Channel hierarchy:
 *  - Conversations: Messages, Mentions
 *  - Social: Friend Requests
 *  - Voice: Voice Calls
 *
 * Per-conversation channels (individual DM/channel granularity) are not implemented —
 * all messages share a single "Messages" channel. Users control muting per-channel
 * within the app's notification settings instead.
 *
 * Sounds: channels created without setSound() are SILENT on Android 8+, so every
 * channel explicitly gets the device's default notification sound (ringtone for
 * incoming voice calls). Users can still override the sound per channel in the
 * system notification settings.
 */
class ChannelRegistrator(val context: Context) {
    companion object {
        // Groups
        const val CHANNEL_ID_GROUP_CONVERSATIONS = "com.tribixbite.stoatally.c2dm.conversations"
        const val CHANNEL_ID_GROUP_SOCIAL = "com.tribixbite.stoatally.c2dm.social"
        const val CHANNEL_ID_GROUP_VOICE = "com.tribixbite.stoatally.c2dm.voice"

        // Channels
        const val CHANNEL_ID_GROUP_CONVERSATIONS_MESSAGES =
            "com.tribixbite.stoatally.c2dm.conversations.messages"
        const val CHANNEL_ID_GROUP_CONVERSATIONS_MENTIONS =
            "com.tribixbite.stoatally.c2dm.conversations.mentions"
        const val CHANNEL_ID_GROUP_SOCIAL_FRIENDREQUESTS =
            "com.tribixbite.stoatally.c2dm.social.friendrequests"
        const val CHANNEL_ID_GROUP_VOICE_CALLS =
            "com.tribixbite.stoatally.c2dm.voice.calls"

        // Ongoing-call foreground-service notification (while in a call).
        const val CHANNEL_ID_GROUP_VOICE_ONGOING =
            "com.tribixbite.stoatally.c2dm.voice.ongoing"

        private val ALL_CHANNEL_IDS = listOf(
            CHANNEL_ID_GROUP_CONVERSATIONS_MESSAGES,
            CHANNEL_ID_GROUP_CONVERSATIONS_MENTIONS,
            CHANNEL_ID_GROUP_SOCIAL_FRIENDREQUESTS,
            CHANNEL_ID_GROUP_VOICE_CALLS,
            CHANNEL_ID_GROUP_VOICE_ONGOING,
        )

        // One-time migration flag: channels created by older builds had no sound
        // configured (silent). Deleting + recreating them once applies the new
        // sound settings to existing installs without resetting user
        // customizations on every launch.
        private const val PREFS_NAME = "stoatally_notification_channels"
        // v3: re-runs the one-time channel recreation so existing installs pick
        // up the device-default sounds on the message / mention / friend-request
        // / voice-call channels (replaces the personal-use bundled pack).
        private const val KEY_SOUNDS_MIGRATED = "sounds_migrated_v3"
    }

    private val notificationManager =
        getSystemService(context, NotificationManager::class.java) as NotificationManager

    private fun registerGroups() {
        notificationManager.createNotificationChannelGroups(
            listOf(
                NotificationChannelGroup(
                    CHANNEL_ID_GROUP_CONVERSATIONS,
                    context.getString(R.string.notification_channel_group_conversations)
                ),
                NotificationChannelGroup(
                    CHANNEL_ID_GROUP_SOCIAL,
                    context.getString(R.string.notification_channel_group_social)
                ),
                NotificationChannelGroup(
                    CHANNEL_ID_GROUP_VOICE,
                    context.getString(R.string.notification_channel_group_voice)
                ),
            )
        )
    }

    private fun registerChannels() {
        // Device default notification sound; null only on devices with no default
        // sound configured (channel then stays silent, as before).
        val notificationSound =
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val notificationAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        // Incoming voice calls should ring like a call, not ping like a message.
        val ringtoneSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val ringtoneAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        notificationManager.createNotificationChannels(
            listOf(
                // Messages — DM and channel messages (high priority for heads-up display)
                NotificationChannel(
                    CHANNEL_ID_GROUP_CONVERSATIONS_MESSAGES,
                    context.getString(R.string.notification_channel_messages),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    group = CHANNEL_ID_GROUP_CONVERSATIONS
                    description = context.getString(R.string.notification_channel_messages_description)
                    setSound(notificationSound, notificationAttributes)
                },
                // Mentions — @user, @everyone, @here (high priority)
                NotificationChannel(
                    CHANNEL_ID_GROUP_CONVERSATIONS_MENTIONS,
                    context.getString(R.string.notification_channel_mentions),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    group = CHANNEL_ID_GROUP_CONVERSATIONS
                    description = context.getString(R.string.notification_channel_mentions_description)
                    setSound(notificationSound, notificationAttributes)
                },
                // Friend requests (default priority)
                NotificationChannel(
                    CHANNEL_ID_GROUP_SOCIAL_FRIENDREQUESTS,
                    context.getString(R.string.notification_channel_friend_requests),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    group = CHANNEL_ID_GROUP_SOCIAL
                    description = context.getString(R.string.notification_channel_friend_requests_description)
                    setSound(notificationSound, notificationAttributes)
                },
                // Voice calls (high priority — needs to alert user immediately)
                NotificationChannel(
                    CHANNEL_ID_GROUP_VOICE_CALLS,
                    context.getString(R.string.notification_channel_voice_calls),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    group = CHANNEL_ID_GROUP_VOICE
                    description = context.getString(R.string.notification_channel_voice_calls_description)
                    setSound(ringtoneSound, ringtoneAttributes)
                },
                // Ongoing call — quiet channel for the persistent call notification
                NotificationChannel(
                    CHANNEL_ID_GROUP_VOICE_ONGOING,
                    context.getString(R.string.voice_notification_channel_ongoing),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    group = CHANNEL_ID_GROUP_VOICE
                    description = context.getString(R.string.voice_notification_channel_ongoing_description)
                    setSound(null, null)
                },
            )
        )
    }

    /**
     * Deletes previously-created channels once so the sound settings below take
     * effect on installs that already ran an older (silent) build. The system
     * caches channel definitions, so simply adding setSound() would not change
     * anything for existing channels.
     */
    private fun migrateSilentChannelsOnce() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SOUNDS_MIGRATED, false)) return
        ALL_CHANNEL_IDS.forEach { channelId ->
            notificationManager.deleteNotificationChannel(channelId)
        }
        prefs.edit().putBoolean(KEY_SOUNDS_MIGRATED, true).apply()
    }

    fun register() {
        registerGroups()
        migrateSilentChannelsOnce()
        registerChannels()
    }
}