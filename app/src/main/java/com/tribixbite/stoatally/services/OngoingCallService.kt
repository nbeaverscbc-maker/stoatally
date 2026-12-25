package com.tribixbite.stoatally.services

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.activities.MainActivity
import com.tribixbite.stoatally.c2dm.ChannelRegistrator
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Foreground service that runs while the user is connected to a voice channel.
 *
 * Ported from upstream Stoat's OngoingCallService (minus the Telecom
 * registration, which the fork doesn't use): posts a persistent CallStyle
 * notification with a chronometer and keeps the process in the foreground so
 * the LiveKit room — which lives in the voice UI's composition — survives
 * app switches and screen-off instead of being frozen or killed.
 *
 * Hangup / mute requests from the notification are relayed through
 * [hangupEvents] / [muteEvents], collected by VoiceSheet.
 */
class OngoingCallService : Service() {

    companion object {
        private const val ACTION_START =
            "com.tribixbite.stoatally.services.OngoingCallService.START"
        private const val ACTION_HANGUP =
            "com.tribixbite.stoatally.services.OngoingCallService.HANGUP"
        private const val ACTION_STOP =
            "com.tribixbite.stoatally.services.OngoingCallService.STOP"
        private const val ACTION_TOGGLE_MUTE =
            "com.tribixbite.stoatally.services.OngoingCallService.TOGGLE_MUTE"
        private const val ACTION_UPDATE_STATE =
            "com.tribixbite.stoatally.services.OngoingCallService.UPDATE_STATE"

        private const val EXTRA_CHANNEL_ID = "channelId"
        private const val EXTRA_CHANNEL_NAME = "channelName"
        private const val EXTRA_MIC_MUTED = "micMuted"

        private const val NOTIFICATION_ID = 67

        /** Emits when the user hangs up from the notification. */
        val hangupEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Emits when the user toggles mute from the notification. */
        val muteEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        fun start(context: Context, channelId: String, channelName: String?) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, OngoingCallService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_CHANNEL_ID, channelId)
                    .putExtra(EXTRA_CHANNEL_NAME, channelName)
            )
        }

        fun updateMicMuted(context: Context, muted: Boolean) {
            try {
                context.startService(
                    Intent(context, OngoingCallService::class.java)
                        .setAction(ACTION_UPDATE_STATE)
                        .putExtra(EXTRA_MIC_MUTED, muted)
                )
            } catch (e: IllegalStateException) {
                Log.w("OngoingCallService", "Could not deliver mic state to call service", e)
            }
        }

        fun stop(context: Context) {
            try {
                context.startService(
                    Intent(context, OngoingCallService::class.java).setAction(ACTION_STOP)
                )
            } catch (e: IllegalStateException) {
                Log.w("OngoingCallService", "Could not deliver stop to call service", e)
            }
        }
    }

    private var registeredChannelId: String? = null
    private var currentChannelName: String? = null
    private var callStartedAt = 0L
    private var isMicMuted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val channelId = intent.getStringExtra(EXTRA_CHANNEL_ID) ?: return START_NOT_STICKY
                val channelName = intent.getStringExtra(EXTRA_CHANNEL_NAME)
                    ?: getString(R.string.voice_notification_fallback_channel_name)

                currentChannelName = channelName
                if (registeredChannelId != channelId) {
                    callStartedAt = System.currentTimeMillis()
                }

                ChannelRegistrator(this).register()
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildNotification(channelName),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else {
                        0
                    }
                )
                registeredChannelId = channelId
            }

            ACTION_HANGUP -> hangupEvents.tryEmit(Unit)

            ACTION_TOGGLE_MUTE -> muteEvents.tryEmit(Unit)

            ACTION_UPDATE_STATE -> {
                val muted = intent.getBooleanExtra(EXTRA_MIC_MUTED, false)
                if (muted != isMicMuted) {
                    isMicMuted = muted
                    currentChannelName?.let { channelName ->
                        try {
                            NotificationManagerCompat.from(this)
                                .notify(NOTIFICATION_ID, buildNotification(channelName))
                        } catch (e: SecurityException) {
                            Log.w("OngoingCallService", "Could not update call notification", e)
                        }
                    }
                }
            }

            ACTION_STOP -> {
                registeredChannelId = null
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away ends the call, like the rest of the system.
        hangupEvents.tryEmit(Unit)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun buildNotification(channelName: String): Notification {
        val caller = Person.Builder()
            .setName(channelName)
            .setImportant(true)
            .build()

        val hangupIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, OngoingCallService::class.java).setAction(ACTION_HANGUP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val toggleMuteIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OngoingCallService::class.java).setAction(ACTION_TOGGLE_MUTE),
            PendingIntent.FLAG_IMMUTABLE
        )
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(
            this, ChannelRegistrator.CHANNEL_ID_GROUP_VOICE_ONGOING
        )
            .setSmallIcon(R.drawable.icn_call_24dp__fill)
            .setContentTitle(channelName)
            .setContentText(getString(R.string.voice_notification_ongoing_call))
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(caller, hangupIntent))
            .addAction(
                if (isMicMuted) R.drawable.icn_mic_24dp else R.drawable.icn_mic_off_24dp,
                getString(
                    if (isMicMuted) R.string.voice_action_unmute else R.string.voice_action_mute
                ),
                toggleMuteIntent
            )
            .addPerson(caller)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(true)
            .setWhen(callStartedAt)
            .setUsesChronometer(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}