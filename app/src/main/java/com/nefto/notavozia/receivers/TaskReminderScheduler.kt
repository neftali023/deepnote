package com.nefto.notavozia.receivers

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Programa recordatorios de tareas con AlarmManager.
 * Un recordatorio por tarea como máximo: el requestCode es estable
 * (derivado del id de la nota + el texto de la tarea) y el PendingIntent
 * usa FLAG_UPDATE_CURRENT, así que programar otro para la misma tarea
 * sustituye al anterior.
 */
object TaskReminderScheduler {

    const val ACTION_TASK_REMINDER = "com.nefto.notavozia.ACTION_TASK_REMINDER"
    const val EXTRA_NOTE_ID = "note_id"
    const val EXTRA_TASK_TEXT = "task_text"
    const val EXTRA_NOTE_TITLE = "note_title"

    const val CHANNEL_ID = "task_reminders"
    private const val CHANNEL_NAME = "Recordatorios de tareas"

    /**
     * Código estable para la alarma y la notificación de una tarea.
     * Derivado del id de la nota y del texto de la tarea, siempre
     * no negativo y el mismo para la misma tarea.
     */
    fun requestCode(noteId: Long, taskText: String): Int =
        ((noteId * 31L + taskText.hashCode().toLong()) and 0x7fffffffL).toInt()

    /** Crea el canal de notificación de recordatorios si no existe. */
    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Avisos de las tareas con recordatorio"
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Programa el recordatorio de una tarea. Alarma exacta si el sistema
     * lo permite (SCHEDULE_EXACT_ALARM concedido); si no, alarma
     * inexacta que el sistema puede retrasar un poco.
     */
    fun schedule(context: Context, noteId: Long, taskText: String, noteTitle: String, triggerAtMillis: Long) {
        createChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = reminderIntent(context, noteId, taskText, noteTitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    /** Cancela el recordatorio de una tarea, si lo había. */
    fun cancel(context: Context, noteId: Long, taskText: String, noteTitle: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(reminderIntent(context, noteId, taskText, noteTitle))
    }

    private fun reminderIntent(
        context: Context,
        noteId: Long,
        taskText: String,
        noteTitle: String
    ): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TASK_REMINDER
            putExtra(EXTRA_NOTE_ID, noteId)
            putExtra(EXTRA_TASK_TEXT, taskText)
            putExtra(EXTRA_NOTE_TITLE, noteTitle)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(noteId, taskText),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
