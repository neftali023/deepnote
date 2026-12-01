package com.nefto.notavozia.receivers

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nefto.notavozia.MainActivity

/**
 * Recibe la alarma de un recordatorio de tarea y muestra una
 * notificación con el texto de la tarea. Al tocarla se abre la app
 * (MainActivity): la notificación lleva el id de la nota en el extra
 * [TaskReminderScheduler.EXTRA_NOTE_ID] para que en el futuro se pueda
 * navegar directamente al detalle; hoy MainActivity no lee ese extra,
 * así que la app abre en su pantalla inicial.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(TaskReminderScheduler.EXTRA_NOTE_ID, 0L)
        val taskText = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_TEXT)
            ?.takeIf { it.isNotBlank() } ?: return
        val noteTitle = intent.getStringExtra(TaskReminderScheduler.EXTRA_NOTE_TITLE)
            ?.takeIf { it.isNotBlank() } ?: "DeepNote"

        TaskReminderScheduler.createChannel(context)

        // Al tocar la notificación se abre la app con el id de la nota.
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(TaskReminderScheduler.EXTRA_NOTE_ID, noteId)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            TaskReminderScheduler.requestCode(noteId, taskText),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, TaskReminderScheduler.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Recordatorio: $noteTitle")
            .setContentText(taskText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(taskText))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        NotificationManagerCompat.from(context).notify(
            TaskReminderScheduler.requestCode(noteId, taskText),
            notification
        )
    }
}
