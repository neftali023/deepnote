package com.nefto.notavozia.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nefto.notavozia.MainActivity
import com.nefto.notavozia.R

/**
 * Servicio en primer plano que acompaña la grabación: mantiene la app
 * viva (y la grabación en curso) aunque se apague la pantalla o la app
 * pase a segundo plano. La grabación en sí sigue en RecordViewModel /
 * AudioRecorder; este servicio solo la protege y muestra la notificación
 * "Grabando…" con la acción Detener.
 *
 * La acción Detener abre MainActivity con ACTION_STOP_RECORDING y la
 * actividad detiene la grabación desde el ViewModel (MainActivity está
 * en singleTop, así que el intent llega a la instancia que ya graba).
 */
class RecordingService : Service() {

    companion object {
        const val ACTION_STOP_RECORDING = "com.nefto.notavozia.STOP_RECORDING"
        private const val CHANNEL_ID = "notavozia_recording"
        private const val NOTIFICATION_ID = 1

        /** Arranca el servicio en primer plano (llamar al empezar a grabar). */
        fun start(context: Context) {
            val intent = Intent(context, RecordingService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        /** Detiene el servicio (llamar al terminar o cancelar la grabación). */
        fun stop(context: Context) {
            context.stopService(Intent(context, RecordingService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Grabación",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Aviso mientras DeepNote está grabando" }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        // Si el sistema mata el servicio, no lo recrea solo: la grabación
        // ya terminó o se detuvo desde la app.
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_STOP_RECORDING
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val stop = PendingIntent.getActivity(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Grabando…")
            .setContentText("DeepNote sigue grabando en segundo plano")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openApp)
            .addAction(0, "Detener", stop)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
