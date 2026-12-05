package com.medsreminder.core.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.medsreminder.MainActivity
import com.medsreminder.R
import com.medsreminder.core.alarm.NotificationActionReceiver
import com.medsreminder.data.local.entity.MedicationEntity
import com.medsreminder.data.local.entity.MedicationGroupWithMedications
import com.medsreminder.utils.TimeFormat
import java.time.LocalDate

/**
 * Handles creation and presentation of notifications with dynamic sound channels.
 */
class NotificationHelper(private val context: Context) {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        private const val TAG = "NotificationHelper"
        const val DEFAULT_CHANNEL_ID = "meds_reminder_alarm_channel_v2"
        const val PRE_ALARM_CHANNEL_ID = "meds_pre_alarm_silent_channel"

        /** System screen where the user re-enables the app's notifications and channels. */
        fun appNotificationSettingsIntent(context: Context): Intent =
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            }

        const val ACTION_CONFIRM = "com.medsreminder.ACTION_CONFIRM"
        // Keeps its original value so notifications posted before an update still resolve.
        const val ACTION_SNOOZE_DEFAULT = "com.medsreminder.ACTION_SNOOZE_15"
        const val LEGACY_SNOOZE_MINUTES = 15
        const val ACTION_SNOOZE_1H = "com.medsreminder.ACTION_SNOOZE_1H"
        const val ACTION_CANCEL_TODAY = "com.medsreminder.ACTION_CANCEL_TODAY"
        const val ACTION_DISMISS_PRE_ALARM = "com.medsreminder.ACTION_DISMISS_PRE_ALARM"
        const val ACTION_UNDO_INTAKE = "com.medsreminder.ACTION_UNDO_INTAKE"

        const val EXTRA_GROUP_ID = "extra_group_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_DOSE_EPOCH_DAY = "extra_dose_epoch_day"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"

        const val PRE_ALARM_ID_OFFSET = 100_000
        const val FULLSCREEN_INTENT_OFFSET = 50_000
        const val UNDO_ID_OFFSET = 150_000
        const val UNDO_WINDOW_MS = 10 * 60 * 1000L
    }

    /**
     * Resolves or dynamically registers a NotificationChannel configured with the given custom ringtone URI.
     */
    fun getOrCreateChannelForSound(ringtoneUriString: String?): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return DEFAULT_CHANNEL_ID

        val channelId = if (ringtoneUriString.isNullOrBlank()) {
            DEFAULT_CHANNEL_ID
        } else {
            "meds_channel_tone_${ringtoneUriString.hashCode()}"
        }

        if (notificationManager.getNotificationChannel(channelId) == null) {
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_ALARM)
                .build()

            val soundUri = ringtoneUriString?.let { Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val channelName = if (ringtoneUriString.isNullOrBlank()) {
                context.getString(R.string.notif_channel_default_name)
            } else {
                context.getString(R.string.notif_channel_custom_name)
            }

            val channel = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_description)
                setSound(soundUri, audioAttributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 500)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
            }
            notificationManager.createNotificationChannel(channel)
        }
        return channelId
    }

    /**
     * Resolves or registers a silent low-priority channel for advance notifications.
     */
    fun getOrCreatePreAlarmChannel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (notificationManager.getNotificationChannel(PRE_ALARM_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    PRE_ALARM_CHANNEL_ID,
                    context.getString(R.string.notif_channel_pre_alarm_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_pre_alarm_description)
                    enableVibration(false)
                    setSound(null, null)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
        return PRE_ALARM_CHANNEL_ID
    }

    /**
     * Builds and presents an ongoing, interactive medication notification.
     * Ringing: full-screen popup on the ringtone channel. Silent: the same notification and actions
     * re-posted on the silent channel once the ring timeout expires, so the dose stays answerable.
     */
    fun showMedicationNotification(
        groupWithMeds: MedicationGroupWithMedications,
        personName: String,
        ringtoneUriString: String?,
        doseDate: LocalDate,
        snoozeMinutes: Int,
        silent: Boolean = false
    ) {
        val group = groupWithMeds.group
        val channelId = if (silent) getOrCreatePreAlarmChannel() else getOrCreateChannelForSound(ringtoneUriString)
        val notificationId = group.id.toInt()

        // Cancel any pending pre-alarm notification for this group
        cancelNotification(notificationId + PRE_ALARM_ID_OFFSET)
        // Updating in place may keep a looping ringtone alive; remove the ringing one first.
        if (silent) cancelNotification(notificationId)

        val activeMeds = groupWithMeds.activeMedicationsForDate(doseDate)
        val medListSummary = medicationListSummary(activeMeds)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Full Screen Popup Intent (AlarmActivity)
        val fullScreenIntent = Intent(context, com.medsreminder.ui.alarm.AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(com.medsreminder.ui.alarm.AlarmActivity.EXTRA_GROUP_ID, group.id)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            notificationId + FULLSCREEN_INTENT_OFFSET,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action PendingIntents (Android SystemUI strictly displays up to 3 actions reliably)
        val confirmIntent = createActionPendingIntent(ACTION_CONFIRM, group.id, notificationId, doseDate, 1)
        // The minutes travel with the action, so the button applies exactly what its label promised
        // even if the setting changes while the notification is up.
        val snoozeDefaultIntent = createActionPendingIntent(
            ACTION_SNOOZE_DEFAULT, group.id, notificationId, doseDate, 2, snoozeMinutes = snoozeMinutes
        )
        val snooze1hIntent = createActionPendingIntent(ACTION_SNOOZE_1H, group.id, notificationId, doseDate, 3)

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_medication)
            .setContentTitle(
                context.getString(
                    if (silent) R.string.notif_dose_pending_title else R.string.notif_dose_time_title,
                    group.name
                )
            )
            .setContentText(context.getString(R.string.notif_dose_text, personName, medListSummary))
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    context.getString(
                        R.string.notif_dose_big_text,
                        personName,
                        medListSummary,
                        TimeFormat.format(context, group.scheduledTime)
                    )
                )
            )
            .setContentIntent(contentPendingIntent)
            .setPriority(if (silent) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_MAX)
            .setCategory(if (silent) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(false)
            .setOngoing(true) // Prevent accidental swipe until user takes action
            .addAction(R.drawable.ic_check, context.getString(R.string.notif_action_taken), confirmIntent)
            .addAction(R.drawable.ic_snooze, context.getString(R.string.notif_action_snooze_minutes, snoozeMinutes), snoozeDefaultIntent)
            .addAction(R.drawable.ic_schedule, context.getString(R.string.notif_action_snooze_1h), snooze1hIntent)
        if (!silent) builder.setFullScreenIntent(fullScreenPendingIntent, true)

        notificationManager.notify(notificationId, builder.build())
    }

    private fun medicationListSummary(activeMeds: List<MedicationEntity>): String =
        if (activeMeds.isEmpty()) {
            context.getString(R.string.notif_no_medications_assigned)
        } else {
            activeMeds.joinToString(", ") { med ->
                med.dosage?.let { context.getString(R.string.notif_medication_with_dosage, med.name, it) } ?: med.name
            }
        }

    /** True while the group's main dose notification (ringing or silent) is still showing. */
    fun isDoseNotificationActive(groupId: Long): Boolean =
        notificationManager.activeNotifications.any { it.id == groupId.toInt() }

    /**
     * Whether a dose alarm can reach the user at all: the alarm is delivered only as a
     * notification, so a denied POST_NOTIFICATIONS permission, app-level notifications turned
     * off, or a blocked dose channel silently drops every reminder.
     */
    fun canPostDoseNotifications(): Boolean {
        if (!notificationManager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return notificationManager.notificationChannels
            .filter { it.id != PRE_ALARM_CHANNEL_ID }
            .none { it.importance == NotificationManager.IMPORTANCE_NONE }
    }

    /** Android 14+ can revoke full-screen intents; without it the alarm is only a heads-up. */
    fun canUseFullScreenIntent(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notificationManager.canUseFullScreenIntent()

    /**
     * Builds and presents a silent advance warning notification (15/30 mins before alarm).
     */
    fun showPreAlarmNotification(
        groupWithMeds: MedicationGroupWithMedications,
        personName: String,
        minutesBefore: Int,
        doseDate: LocalDate
    ) {
        val group = groupWithMeds.group
        val channelId = getOrCreatePreAlarmChannel()
        val notificationId = group.id.toInt() + PRE_ALARM_ID_OFFSET

        val activeMeds = groupWithMeds.activeMedicationsForDate(doseDate)
        val medListSummary = medicationListSummary(activeMeds)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val confirmIntent = createActionPendingIntent(ACTION_CONFIRM, group.id, notificationId, doseDate, 11)
        val cancelIntent = createActionPendingIntent(ACTION_CANCEL_TODAY, group.id, notificationId, doseDate, 12)
        val dismissIntent = createActionPendingIntent(ACTION_DISMISS_PRE_ALARM, group.id, notificationId, doseDate, 13)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_medication)
            .setContentTitle(context.getString(R.string.notif_pre_alarm_title, minutesBefore, group.name))
            .setContentText(
                context.getString(
                    R.string.notif_pre_alarm_text,
                    personName,
                    medListSummary,
                    TimeFormat.format(context, group.scheduledTime)
                )
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    context.getString(
                        R.string.notif_pre_alarm_big_text,
                        personName,
                        medListSummary,
                        TimeFormat.format(context, group.scheduledTime)
                    )
                )
            )
            .setContentIntent(contentPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .addAction(R.drawable.ic_check, context.getString(R.string.notif_action_mark_taken), confirmIntent)
            .addAction(R.drawable.ic_close, context.getString(R.string.notif_action_skip_today), cancelIntent)
            .addAction(R.drawable.ic_snooze, context.getString(R.string.notif_action_silence), dismissIntent)
            .build()

        notificationManager.notify(notificationId, notification)
    }

    /**
     * Quiet receipt for an intake confirmed outside the app (widget, notification), where no
     * snackbar can offer an undo. Expires after [UNDO_WINDOW_MS] so a stale undo can't erase a
     * dose confirmed long ago.
     */
    fun showIntakeConfirmedNotification(groupId: Long, groupName: String) {
        val notificationId = groupId.toInt() + UNDO_ID_OFFSET
        val undoIntent = createActionPendingIntent(ACTION_UNDO_INTAKE, groupId, notificationId, LocalDate.now(), 21)

        val notification = NotificationCompat.Builder(context, getOrCreatePreAlarmChannel())
            .setSmallIcon(R.drawable.ic_check)
            .setContentTitle(context.getString(R.string.notif_intake_recorded_title, groupName))
            .setContentText(context.getString(R.string.notif_intake_recorded_text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setTimeoutAfter(UNDO_WINDOW_MS)
            .addAction(R.drawable.ic_close, context.getString(R.string.notif_action_undo), undoIntent)
            .build()

        notificationManager.notify(notificationId, notification)
    }

    fun cancelNotification(notificationId: Int) {
        notificationManager.cancel(notificationId)
    }

    /**
     * Immediately silences ongoing alarm audio and terminates vibration.
     * Requests and abandons exclusive audio focus on USAGE_ALARM to evict the system NotificationPlayer,
     * cycles stream mute for hardware-level termination, and cancels active vibrators.
     */
    fun silenceAlarmAudio() {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val alarmAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                        .setAudioAttributes(alarmAttributes)
                        .build()
                    audioManager.requestAudioFocus(focusRequest)
                    audioManager.abandonAudioFocusRequest(focusRequest)
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    @Suppress("DEPRECATION")
                    audioManager.abandonAudioFocus(null)
                }

                // Transient stream mute cycle as secondary hardware failsafe across custom OEM roms
                runCatching {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_ALARM, AudioManager.ADJUST_MUTE, 0)
                    audioManager.adjustStreamVolume(AudioManager.STREAM_ALARM, AudioManager.ADJUST_UNMUTE, 0)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to silence alarm audio stream", e)
        }

        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cancel vibration", e)
        }
    }

    /**
     * Cancels all notifications associated with a medication group:
     * main alarm, pre-alarm, undo receipt (any later transition makes it stale) and optional
     * interactive notification. Also immediately silences any active ringing audio stream.
     */
    fun cancelAllForGroup(groupId: Long, additionalNotificationId: Int? = null) {
        val baseId = groupId.toInt()
        cancelNotification(baseId)
        cancelNotification(baseId + PRE_ALARM_ID_OFFSET)
        cancelNotification(baseId + UNDO_ID_OFFSET)
        additionalNotificationId?.let { cancelNotification(it) }
        silenceAlarmAudio()
    }

    private fun createActionPendingIntent(
        action: String,
        groupId: Long,
        notificationId: Int,
        doseDate: LocalDate,
        suffix: Int,
        snoozeMinutes: Int? = null
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_GROUP_ID, groupId)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            putExtra(EXTRA_DOSE_EPOCH_DAY, doseDate.toEpochDay())
            snoozeMinutes?.let { putExtra(EXTRA_SNOOZE_MINUTES, it) }
        }
        val requestCode = (groupId * 100 + suffix).toInt()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
