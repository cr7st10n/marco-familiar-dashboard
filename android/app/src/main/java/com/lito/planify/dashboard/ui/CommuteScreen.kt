package com.lito.planify.dashboard.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.planify.dashboard.data.Commute
import com.lito.planify.dashboard.data.CommuteBus
import com.lito.planify.dashboard.data.CommuteCar
import com.lito.planify.dashboard.ui.theme.Palette
import com.lito.planify.dashboard.ui.theme.Type
import java.time.Duration
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val CarColor = Color(0xFFE31937)
private val BusColor = Color(0xFF0D4DA1) // líneas H de la Nova Xarxa de TMB
private val WalkColor = Color(0xFF8E8E93)
private val WaitColor = Color(0xFFF5A623)

/** Un tramo del camino: emoji, qué es, minutos y color (para el desglose y la barra). */
private data class Leg(val emoji: String, val label: String, val min: Int, val color: Color)

/** Cómo ir si sales ahora: los tramos, el total y la hora de llegada (null si no se puede calcular). */
private data class Plan(val legs: List<Leg>, val total: Int, val arrival: LocalDateTime)

private fun carPlan(c: CommuteCar?, now: LocalDateTime): Plan? {
    val drive = c?.min?.roundToInt() ?: return null
    val parking = c.parking_min?.roundToInt() ?: 0
    val legs = listOf(Leg("🅿️", "Al parking y salir", parking, WalkColor), Leg("🚗", "Conduciendo", drive, CarColor)).filter { it.min > 0 }
    val total = legs.sumOf { it.min }
    return Plan(legs, total, now.plusMinutes(total.toLong()))
}

/** Los pasos del bus en hora local, ordenados. */
private fun busTimes(b: CommuteBus?): List<LocalDateTime> = b?.pasos.orEmpty().mapNotNull {
    runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime() }.getOrNull()
}.sorted()

/** El primer bus que pasa cuando ya has llegado a la parada (saliendo ahora). */
private fun busPlan(b: CommuteBus?, now: LocalDateTime): Plan? {
    b ?: return null
    val walk = b.a_pie_min?.roundToInt() ?: 0
    val ride = b.viaje_min?.roundToInt() ?: return null
    val walkEnd = b.a_pie_final_min?.roundToInt() ?: 0
    val atStop = now.plusMinutes(walk.toLong())
    val bus = busTimes(b).firstOrNull { !it.isBefore(atStop) } ?: return null
    val wait = Duration.between(atStop, bus).toMinutes().toInt().coerceAtLeast(0)
    val legs = listOf(
        Leg("🚶", "A la parada", walk, WalkColor),
        Leg("⏳", "Esperando", wait, WaitColor),
        Leg("🚌", "En el ${b.linea ?: "bus"}", ride, BusColor),
        Leg("🚶", "Hasta la puerta", walkEnd, WalkColor),
    ).filter { it.min > 0 }
    val arrival = bus.plusMinutes((ride + walkEnd).toLong())
    return Plan(legs, Duration.between(now, arrival).toMinutes().toInt(), arrival)
}

/**
 * El camino al cole (o al [Commute.destino] que sea), siempre de dos formas: en coche (Waze con el tráfico de ahora +
 * los minutos del parking) y en bus (el primer bus que da tiempo a coger, con la espera). La más rápida, destacada.
 */
@Composable
fun CommuteScreen(trip: Commute, now: LocalDateTime) {
    val car = carPlan(trip.coche, now)
    val bus = busPlan(trip.bus, now)
    val best = listOfNotNull(car?.let { "car" to it.total }, bus?.let { "bus" to it.total }).minByOrNull { it.second }?.first
    val destino = trip.destino ?: "Destino"
    ScreenPadding {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            // Cabecera: a dónde y qué conviene ahora
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("CAMINO AL ${destino.uppercase()}", style = Type.Label)
                    Text("Si sales ahora, a las ${now.format(HM)}", style = Type.Title.copy(fontWeight = FontWeight.SemiBold))
                }
                val win = when (best) { "car" -> car?.let { "Coche" to it }; "bus" -> bus?.let { (trip.bus?.linea ?: "Bus") to it }; else -> null }
                win?.let { (name, plan) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.background(Palette.Online.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 28.dp, vertical = 14.dp)
                    ) {
                        Icon(Icons.Filled.EmojiEvents, null, tint = Palette.Online, modifier = Modifier.size(36.dp))
                        Text("Hoy conviene: $name · llegas a las ${plan.arrival.format(HM)}", style = Type.Body.copy(color = Palette.Online, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                ModeCard(
                    title = "Coche", accent = CarColor, best = best == "car", plan = car,
                    icon = { TeslaModelY(CarColor, Modifier.width(132.dp).height(54.dp)) },
                    empty = "Sin datos de tráfico ahora mismo",
                    footer = trip.coche?.let { c -> listOfNotNull(c.ruta?.removeSuffix(" Barcelona")?.let { "por $it" }, c.km?.let { String.format(Spanish, "%.1f km", it) }).joinToString(" · ").ifEmpty { null } },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ModeCard(
                    title = "Bus ${trip.bus?.linea ?: ""}".trim(), accent = BusColor, best = best == "bus", plan = bus,
                    icon = { BusBadge(trip.bus?.linea) },
                    empty = "Sin buses a la vista (de noche o sin datos de TMB)",
                    footer = trip.bus?.parada?.let { "Parada $it" },
                    extra = { NextBuses(trip.bus, now) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    accent: Color,
    best: Boolean,
    plan: Plan?,
    icon: @Composable () -> Unit,
    empty: String,
    footer: String?,
    modifier: Modifier,
    extra: @Composable () -> Unit = {},
) {
    val shape = RoundedCornerShape(36.dp)
    Column(
        modifier
            .background(Palette.Card, shape)
            .border(if (best) 4.dp else 1.dp, if (best) Palette.Online else Palette.CardBorder, shape)
            .padding(32.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon()
            Text(title, style = Type.Large.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 18.dp).weight(1f))
            if (best) Text("MÁS RÁPIDO", style = Type.Tiny.copy(color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp), modifier = Modifier.background(Palette.Online, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
        if (plan == null) {
            Spacer(Modifier.weight(1f))
            Text(empty, style = Type.Body.copy(color = Palette.InkMuted))
            Spacer(Modifier.weight(1f))
            extra()
            return@Column
        }
        // Los minutos en grande y la hora de llegada
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 18.dp)) {
            Text("${plan.total}", style = Type.Huge.copy(fontSize = 120.sp, lineHeight = 120.sp, color = accent))
            Text("min", style = Type.Title.copy(color = accent), modifier = Modifier.padding(start = 8.dp, bottom = 14.dp))
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 12.dp)) {
                Text("Llegas a las", style = Type.Small)
                Text(plan.arrival.format(HM), style = Type.Title.copy(fontWeight = FontWeight.SemiBold))
            }
        }
        LegBar(plan.legs, Modifier.padding(top = 16.dp))
        // El desglose: cada tramo con su color
        Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            plan.legs.forEach { leg ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).background(leg.color, RoundedCornerShape(4.dp)))
                    Text("${leg.emoji}  ${leg.label}", style = Type.Body, modifier = Modifier.padding(start = 14.dp).weight(1f))
                    Text("${leg.min} min", style = Type.Body.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        extra()
        footer?.let { Text(it, style = Type.Small.copy(color = Palette.InkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)) }
    }
}

/** La barra del camino: cada tramo a lo largo, en proporción a sus minutos. */
@Composable
private fun LegBar(legs: List<Leg>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(18.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        legs.forEach { leg -> Box(Modifier.weight(leg.min.coerceAtLeast(1).toFloat()).fillMaxHeight().background(leg.color, RoundedCornerShape(9.dp))) }
    }
}

/** Los próximos buses por la parada: a qué hora pasan y cuándo hay que salir de casa para cogerlos. */
@Composable
private fun NextBuses(b: CommuteBus?, now: LocalDateTime) {
    val walk = b?.a_pie_min?.roundToInt() ?: 0
    val times = busTimes(b).filter { it.isAfter(now.minusMinutes(1)) }.take(3)
    if (times.isEmpty()) return
    Text("PRÓXIMOS ${b?.linea ?: "BUSES"} POR LA PARADA", style = Type.Tiny.copy(color = Palette.InkMuted, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(bottom = 10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        times.forEach { t ->
            val leave = Duration.between(now, t.minusMinutes(walk.toLong())).toMinutes()
            BusPill(t.format(HM), when { leave < 0 -> "Perdido"; leave == 0L -> "Sal ya"; else -> "Sal en $leave min" }, leave >= 0)
        }
    }
}

@Composable
private fun RowScope.BusPill(time: String, note: String, reachable: Boolean) {
    Column(
        Modifier.weight(1f).background(if (reachable) BusColor.copy(alpha = 0.10f) else Palette.Highlight, RoundedCornerShape(20.dp)).padding(vertical = 12.dp, horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(time, style = Type.Large.copy(fontWeight = FontWeight.SemiBold, color = if (reachable) Palette.Ink else Palette.InkMuted))
        Text(note, style = Type.Small.copy(color = if (reachable) BusColor else Palette.InkMuted, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

/** El icono del bus con el número de la línea (como en las paradas de TMB). */
@Composable
private fun BusBadge(line: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.background(BusColor, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Icon(Icons.Filled.DirectionsBus, null, tint = Color.White, modifier = Modifier.size(38.dp))
        line?.let { Text(it, style = Type.Large.copy(color = Color.White, fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 8.dp)) }
    }
}

/** Silueta de lado de un Tesla Model Y (SUV de techo inclinado), dibujada a mano. */
@Composable
private fun TeslaModelY(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val sx = size.width / 120f
        val sy = size.height / 48f
        fun p(x: Float, y: Float) = Offset(x * sx, y * sy)
        val body = Path().apply {
            moveTo(p(4f, 36f).x, p(4f, 36f).y)
            lineTo(p(4f, 29f).x, p(4f, 29f).y)
            cubicTo(p(5f, 25f).x, p(5f, 25f).y, p(12f, 23.5f).x, p(12f, 23.5f).y, p(30f, 21.5f).x, p(30f, 21.5f).y)
            cubicTo(p(38f, 15f).x, p(38f, 15f).y, p(46f, 10f).x, p(46f, 10f).y, p(58f, 9f).x, p(58f, 9f).y)
            cubicTo(p(74f, 8f).x, p(74f, 8f).y, p(88f, 10f).x, p(88f, 10f).y, p(104f, 19f).x, p(104f, 19f).y)
            cubicTo(p(112f, 21f).x, p(112f, 21f).y, p(116f, 24f).x, p(116f, 24f).y, p(116f, 30f).x, p(116f, 30f).y)
            lineTo(p(116f, 36f).x, p(116f, 36f).y)
            close()
        }
        drawPath(body, color)
        // Ventanillas
        val glass = Path().apply {
            moveTo(p(36f, 21f).x, p(36f, 21f).y)
            cubicTo(p(42f, 15f).x, p(42f, 15f).y, p(49f, 12f).x, p(49f, 12f).y, p(58f, 11.5f).x, p(58f, 11.5f).y)
            lineTo(p(84f, 12f).x, p(84f, 12f).y)
            cubicTo(p(90f, 14f).x, p(90f, 14f).y, p(95f, 17f).x, p(95f, 17f).y, p(98f, 20f).x, p(98f, 20f).y)
            close()
        }
        drawPath(glass, Color.White.copy(alpha = 0.55f))
        drawLine(color, p(67f, 11.5f), p(66f, 21f), strokeWidth = 2.2f * sx)
        // Ruedas
        listOf(28f, 94f).forEach { x ->
            drawCircle(Color(0xFF222222), radius = 9f * sy, center = p(x, 37f))
            drawCircle(Color(0xFFBDBDBD), radius = 4.5f * sy, center = p(x, 37f))
        }
    }
}
