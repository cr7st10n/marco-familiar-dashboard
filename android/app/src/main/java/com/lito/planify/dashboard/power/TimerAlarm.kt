package com.lito.planify.dashboard.power

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.lito.planify.dashboard.data.Store
import com.lito.planify.dashboard.data.Timers

/**
 * Alarma del sistema a la hora en que acaba el próximo temporizador: si la pantalla está apagada (o la app en segundo
 * plano), la enciende y trae la app al frente, que es la que suena y enseña el aviso. Con la pantalla encendida la app
 * ya lo ve sola; la alarma solo la vuelve a traer delante. Se programa al cambiar los temporizadores y al arrancar.
 */
object TimerAlarm {
    fun reschedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = pendingIntent(context)
        alarms.cancel(pending)
        val at = Timers.nextEnd(Store(context).timers, System.currentTimeMillis()) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarms.canScheduleExactAlarms()) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 1, Intent(context, TimerReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ScreenSchedule.wake(context)
        // Si quedan otros por acabar, la siguiente
        TimerAlarm.reschedule(context)
    }
}
