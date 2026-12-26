package com.lito.planify.dashboard.admin

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log

/**
 * Mantiene encendida la «Depuración inalámbrica» de Android (ADB por Wi-Fi con TLS) en tablets sin root, como la
 * Samsung Tab A11+, para poder actualizar el dashboard desde el servidor sin cable.
 *
 * Android la apaga al reiniciar y cada vez que se cae o cambia el Wi-Fi. Esta clase la vuelve a encender, pero solo
 * si install-samsung.sh ha dado a la app WRITE_SECURE_SETTINGS (`pm grant`): en el XORO (que tiene ADB en el 5555 con
 * su propio script de arranque) y en el emulador no hace nada. Android solo la enciende en redes Wi-Fi que se han
 * aceptado una vez con «Permitir siempre en esta red»; quien se conecte necesita además una clave ADB autorizada.
 */
object AdbWifi {
    private const val TAG = "AdbWifi"
    private const val SETTING = "adb_wifi_enabled" // Settings.Global.ADB_WIFI_ENABLED (oculto en el SDK)
    private const val RETRY_MS = 5_000L

    private val handler = Handler(Looper.getMainLooper())
    private var observer: ContentObserver? = null

    private fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Idempotente: enciende la depuración inalámbrica y vigila para volver a encenderla si Android la apaga. */
    fun keepOn(context: Context) {
        val app = context.applicationContext
        if (!allowed(app)) return
        ensureOn(app)
        if (observer != null) return
        observer = object : ContentObserver(handler) {
            // Se espera un poco: al cambiar de red Android la apaga y la vuelve a evaluar; insistir enseguida choca.
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({ ensureOn(app) }, RETRY_MS)
            }
        }.also { app.contentResolver.registerContentObserver(Settings.Global.getUriFor(SETTING), false, it) }
    }

    private fun ensureOn(context: Context) {
        runCatching {
            if (Settings.Global.getInt(context.contentResolver, SETTING, 0) != 1) {
                Settings.Global.putInt(context.contentResolver, SETTING, 1)
            }
        }.onFailure { Log.w(TAG, "No se pudo encender la depuración inalámbrica", it) }
    }
}
