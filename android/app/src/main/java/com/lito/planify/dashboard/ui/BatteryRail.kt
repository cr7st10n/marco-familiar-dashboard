package com.lito.planify.dashboard.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lito.planify.dashboard.ui.theme.Palette
import com.lito.planify.dashboard.ui.theme.Type

/** Batería del dispositivo: % y si está enchufado. null si no tiene batería (el XORO va siempre a la corriente). */
private data class Battery(val percent: Int, val plugged: Boolean)

private fun Intent.toBattery(): Battery? {
    if (!getBooleanExtra(BatteryManager.EXTRA_PRESENT, false)) return null
    val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    return Battery(level * 100 / scale, getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
}

/**
 * Barra lateral, encima del ⏱: un icono pequeño de la batería con el %. El rayo indica que está enchufada (con la
 * protección de batería de Samsung, enchufada se para en el 80 %); al 20 % o menos y sin enchufar, en rojo.
 * Android avisa de cada cambio (ACTION_BATTERY_CHANGED); en dispositivos sin batería no se pinta nada.
 */
@Composable
internal fun BatteryRailItem() {
    val context = LocalContext.current
    var battery by remember { mutableStateOf<Battery?>(null) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                battery = intent.toBattery()
            }
        }
        // Es un aviso «sticky»: registrarse devuelve ya el último estado
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { battery = it.toBattery() }
        onDispose { context.unregisterReceiver(receiver) }
    }
    val b = battery ?: return
    val low = b.percent <= 20 && !b.plugged
    val color = if (low) Red else Palette.InkMuted
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.height(30.dp)
    ) {
        Icon(
            when {
                b.plugged -> Icons.Outlined.BatteryChargingFull
                low -> Icons.Outlined.BatteryAlert
                else -> Icons.Outlined.BatteryStd
            },
            contentDescription = "Batería",
            tint = color,
            modifier = Modifier.size(24.dp)
        )
        Text("${b.percent} %", style = Type.Tiny.copy(color = color, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}
