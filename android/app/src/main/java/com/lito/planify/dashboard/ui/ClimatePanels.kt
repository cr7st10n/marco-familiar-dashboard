package com.lito.planify.dashboard.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.remember
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.planify.dashboard.data.ShowerSlot
import com.lito.planify.dashboard.data.WaterHeater
import java.time.LocalDateTime
import com.lito.planify.dashboard.data.Zone
import com.lito.planify.dashboard.ui.theme.Palette
import com.lito.planify.dashboard.ui.theme.Type
import kotlin.math.roundToInt

/** Azul de la climatización y naranja del agua caliente. */
internal val ClimateBlue = Color(0xFF2F80ED)
internal val HotWater = Color(0xFFE8743B)
private val Cooling = Color(0xFF2F9FD9)
private val HeatingZone = Color(0xFFE8604C)

/** «Calentando», «Enfriando»… de una zona, con su emoji y color; null si no hay nada que decir. */
internal fun Zone.activity(): Pair<String, Color>? = when {
    accion == "heating" -> "🔥 Calentando" to HeatingZone
    accion == "cooling" -> "❄️ Enfriando" to Cooling
    accion == "drying" -> "💧 Secando" to Cooling
    accion == "fan" -> "🌀 Ventilando" to Palette.InkSoft
    modo == "off" || accion == "off" -> "Apagado" to Palette.InkMuted
    accion == "idle" -> "En reposo" to Palette.InkMuted
    else -> null
}

/** Nombre bonito del modo del termo (Ariston: IMEMORY, GREEN, PROGRAM, BOOST…). */
internal fun heaterMode(mode: String?): String? = when (mode?.uppercase()) {
    null, "" -> null
    "IMEMORY", "I_MEMORY" -> "iMemory"
    "GREEN" -> "Green"
    "BOOST" -> "Boost"
    "PROGRAM", "PROG", "PROGRAMMING" -> "Programado"
    "MANUAL" -> "Manual"
    "OFF" -> "Apagado"
    else -> mode.lowercase().replaceFirstChar { it.uppercase() }
}

/** «3 duchas» / «1 ducha». */
internal fun showers(n: Double): String = n.roundToInt().let { "$it ${if (it == 1) "ducha" else "duchas"}" }

/**
 * Pestaña Casa: las zonas de la climatización (Airzone) en una cuadrícula de 2 columnas, cada una de un color según lo
 * que hace: rojo calentando, azul enfriando, verde encendida pero ya a su temperatura y gris apagada. Con la temperatura
 * grande, humedad, pila baja, encender / apagar y la consigna con − / + (de medio en medio grado). Sin zonas
 * configuradas, el aviso de que falta conectarla.
 */
@Composable
internal fun ZonesPanel(zones: List<Zone>?, actions: HomeCallbacks, modifier: Modifier) {
    Panel(modifier, compact = true) {
        CardHeader("Clima", Icons.Outlined.AcUnit, ClimateBlue, compact = true)
        if (zones.isNullOrEmpty()) {
            Pending("Aquí saldrá la temperatura de cada zona", "Airzone · 4 zonas")
            return@Panel
        }
        Column(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            zones.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { ZoneBox(it, actions, Modifier.weight(1f).fillMaxHeight()) }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Color de la zona: rojo si calienta, azul si enfría, verde si está encendida y a su temperatura, gris apagada. */
private fun Zone.tone(): Color = when {
    temp == null -> Palette.InkMuted
    accion == "heating" -> HeatingZone
    accion == "cooling" || accion == "drying" -> Cooling
    modo == "off" || accion == "off" -> Palette.InkMuted
    else -> ZoneOk
}

private val ZoneOk = Color(0xFF3BA55C)

@Composable
private fun ZoneBox(z: Zone, actions: HomeCallbacks, modifier: Modifier) {
    val on = z.modo != null && z.modo != "off" && z.accion != "off"
    val tone = z.tone()
    val shape = RoundedCornerShape(22.dp)
    val status = when {
        z.temp == null -> "Sin datos"
        z.accion == "heating" -> "🔥 Calentando"
        z.accion == "cooling" -> "❄️ Enfriando"
        z.accion == "drying" -> "💧 Secando"
        z.accion == "fan" -> "🌀 Ventilando"
        !on -> "Apagada"
        else -> "✓ En su punto"
    }
    Column(
        modifier
            .background(if (on) tone.copy(alpha = 0.13f) else Palette.Highlight, shape)
            .border(if (on) 2.dp else 0.dp, if (on) tone.copy(alpha = 0.55f) else Color.Transparent, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Nombre y el botón de encender / apagar
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(z.nombre, style = Type.Small.copy(color = Palette.Ink, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (z.id != null && z.temp != null) {
                Box(
                    Modifier.size(44.dp).background(if (on) tone else Palette.Card, CircleShape).border(1.dp, if (on) tone else Palette.CardBorder, CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { actions.onZonePower(z, !on) },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.PowerSettingsNew, if (on) "Apagar" else "Encender", tint = if (on) Color.White else Palette.InkMuted, modifier = Modifier.size(26.dp)) }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            z.temp?.let { "${it.decimal()}°" } ?: "—",
            style = Type.Title.copy(fontWeight = FontWeight.SemiBold, color = if (on) tone else Palette.InkSoft), maxLines = 1
        )
        Text(status, style = Type.Tiny.copy(color = if (on) tone else Palette.InkMuted, fontWeight = FontWeight.SemiBold), maxLines = 1)
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            z.humedad?.let { Text("💧 ${it.roundToInt()} %", style = Type.Tiny.copy(color = Palette.InkSoft), maxLines = 1) }
            z.bateria?.takeIf { it <= 20 }?.let { Text("🪫 ${it.roundToInt()} %", style = Type.Tiny.copy(color = HeatingZone, fontWeight = FontWeight.SemiBold), maxLines = 1) }
        }
        Spacer(Modifier.weight(1f))
        // La consigna con − / + (solo encendida)
        if (on && z.consigna != null && z.id != null) {
            val step = z.paso ?: 0.5
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                ZoneStep("−", tone) { actions.onZoneTemp(z, z.consigna - step) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${z.consigna.decimal()}°", style = Type.Body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                    Text("objetivo", style = Type.Tiny.copy(color = Palette.InkMuted, fontSize = 14.sp), maxLines = 1)
                }
                ZoneStep("+", tone) { actions.onZoneTemp(z, z.consigna + step) }
            }
        }
    }
}

@Composable
private fun ZoneStep(label: String, tone: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).background(Palette.Card, CircleShape).border(1.5.dp, tone.copy(alpha = 0.6f), CircleShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, style = Type.Large.copy(color = tone, fontWeight = FontWeight.SemiBold)) }
}

/**
 * Pestaña Casa: el termo. A la izquierda un depósito que se llena según la temperatura del agua (entre sus límites), con
 * los grados grandes, las duchas que quedan y el modo; abajo la temperatura pedida con − / + y el botón Boost.
 * Sin datos todavía (no está en HA o no responde), solo el aviso.
 */
@Composable
internal fun WaterHeaterPanel(t: WaterHeater?, actions: HomeCallbacks, modifier: Modifier, now: LocalDateTime = LocalDateTime.now()) {
    Panel(modifier, compact = true) {
        CardHeader("Agua caliente", Icons.Outlined.WaterDrop, HotWater, compact = true)
        if (t == null || !t.disponible) {
            Pending("Aquí saldrá la temperatura del agua y las duchas que quedan", "Termo Ariston Lydos Hybrid · 100 l")
            return@Panel
        }
        val lo = t.min ?: 40.0
        val hi = t.max ?: 65.0
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Tank(t.temp?.let { ((it - lo) / (hi - lo)).toFloat() } ?: 0f, t.calentando == true || t.boost, Modifier.width(54.dp).height(96.dp))
            Column(Modifier.padding(start = 20.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(t.temp.degrees(), style = Type.Title.copy(fontWeight = FontWeight.SemiBold, fontSize = 56.sp, lineHeight = 60.sp), maxLines = 1)
                    t.duchas?.let { Text("🚿 ${showers(it)}", style = Type.Body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, modifier = Modifier.padding(start = 18.dp, bottom = 6.dp)) }
                }
                val status = listOfNotNull(
                    heaterMode(t.modo)?.let { "Modo $it" },
                    if (t.calentando == true) "calentando" else if (t.calentando == false) "en reposo" else null
                ).joinToString(" · ")
                if (status.isNotEmpty()) Text(status, style = Type.Small.copy(color = if (t.calentando == true || t.boost) HotWater else Palette.InkSoft), maxLines = 1)
            }
        }
        NextShowers(t.proximas_duchas.orEmpty(), now)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Objetivo", style = Type.Small.copy(color = Palette.InkSoft), modifier = Modifier.padding(end = 14.dp))
            RoundButton("−", HotWater, size = 56) { t.consigna?.let { if (it - 1 >= lo) actions.onHeaterTemp(it - 1) } }
            Text(t.consigna.degrees(), style = Type.Large.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp))
            RoundButton("+", HotWater, size = 56) { t.consigna?.let { if (it + 1 <= hi) actions.onHeaterTemp(it + 1) } }
            Box(Modifier.weight(1f))
            Chip(if (t.boost) "⚡ Boost activo" else "⚡ Boost", selected = t.boost, color = HotWater, modifier = Modifier.width(200.dp)) { actions.onHeaterBoost(!t.boost) }
        }
    }
}

/** El depósito del termo: contorno redondeado y el agua caliente hasta [level] (0–1); más intensa si calienta. */
@Composable
private fun Tank(level: Float, heating: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = 4.dp.toPx()
        val r = CornerRadius(size.width / 2.6f)
        drawRoundRect(HotWater.copy(alpha = 0.10f), cornerRadius = r)
        val pad = stroke + 4.dp.toPx()
        val inner = Size(size.width - 2 * pad, size.height - 2 * pad)
        val h = inner.height * level.coerceIn(0.08f, 1f)
        drawRoundRect(
            HotWater.copy(alpha = if (heating) 0.95f else 0.7f),
            topLeft = Offset(pad, pad + inner.height - h),
            size = Size(inner.width, h),
            cornerRadius = CornerRadius(inner.width / 3f)
        )
        drawRoundRect(HotWater, cornerRadius = r, style = Stroke(stroke))
    }
}

/** Lo que aún no está conectado: el aviso en gris y, debajo, qué aparato es. */
@Composable
internal fun Pending(what: String, device: String) {
    Text("Pendiente de conectar", style = Type.Body.copy(color = Palette.InkMuted, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 14.dp))
    Text(what, style = Type.Small.copy(color = Palette.InkMuted), modifier = Modifier.padding(top = 4.dp))
    Text(device, style = Type.Tiny.copy(color = Palette.InkMuted), modifier = Modifier.padding(top = 8.dp))
}


/**
 * Las próximas franjas de la programación del termo, cuando el agua estará lista: «Próximas duchas» y una píldora por
 * franja («Hoy 19:00 · 🚿 2 · 45°»). Las que ya han pasado (el servidor publica cada minuto, pero por si acaso) no salen.
 */
@Composable
private fun NextShowers(slots: List<ShowerSlot>, now: LocalDateTime) {
    val next = slots.mapNotNull { s -> runCatching { LocalDateTime.parse(s.hora) }.getOrNull()?.let { it to s } }
        .filter { it.first.isAfter(now) }.take(3)
    if (next.isEmpty()) return
    Text("Próximas duchas", style = Type.Small.copy(color = Palette.InkSoft), modifier = Modifier.padding(top = 18.dp))
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        next.forEachIndexed { i, (at, s) ->
            val day = when (at.toLocalDate()) {
                now.toLocalDate() -> "Hoy"
                now.toLocalDate().plusDays(1) -> "Mañana"
                else -> at.toLocalDate().weekdayName().take(3)
            }
            Column(
                Modifier.weight(1f).background(if (i == 0) HotWater.copy(alpha = 0.16f) else Palette.Highlight, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(day, style = Type.Small.copy(color = if (i == 0) HotWater else Palette.InkSoft), maxLines = 1)
                Text(at.format(HourMinute), style = Type.Large.copy(fontWeight = FontWeight.SemiBold, color = if (i == 0) HotWater else Palette.Ink), maxLines = 1)
                Text(listOfNotNull(s.duchas?.let { "🚿 ${it.roundToInt()}" }, s.temp?.let { "${it.roundToInt()}°" }).joinToString(" · "), style = Type.Small.copy(color = Palette.InkSoft), maxLines = 1)
            }
        }
    }
}
