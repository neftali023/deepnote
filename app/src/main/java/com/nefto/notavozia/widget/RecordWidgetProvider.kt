package com.nefto.notavozia.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.nefto.notavozia.MainActivity
import com.nefto.notavozia.R

/**
 * Widget de DeepNote para la pantalla principal: un botón de micrófono
 * violeta sobre fondo negro. Al pulsarlo abre la app y arranca la
 * grabación directamente (MainActivity procesa el extra
 * "start_recording"; si no hay permiso de micrófono, solo abre Grabar).
 * El widget no pide permisos nuevos.
 */
class RecordWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val intent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_RECORDING, true)
                // MainActivity es singleTop: si ya está abierta, el extra
                // llega por onNewIntent en vez de crear otra instancia.
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val views = RemoteViews(context.packageName, R.layout.widget_record)
            views.setOnClickPendingIntent(R.id.widget_mic_button, pendingIntent)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
