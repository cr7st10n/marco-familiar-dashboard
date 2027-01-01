package com.lito.planify.dashboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.random.Random
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.planify.dashboard.UiState
import com.lito.planify.dashboard.data.Event
import com.lito.planify.dashboard.ui.theme.InterDisplay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle as DateStyle

/**
 * Salvapantallas (tras un minuto sin tocar): sobre roble oscuro con sus aguas y en crema (los colores de la casa), con la letra de Apple (Inter Display), la fecha, la hora
 * muy grande, la próxima cita de hoy (si queda alguna) y el tiempo de ahora con la máxima y la mínima.
 * Todo se mueve unos pocos píxeles cada minuto para que no se quede marcado en la pantalla. Un toque lo quita.
 */
@Composable
fun Screensaver(state: UiState, onWake: () -> Unit) {
    val now = state.now
    // Se desplaza en un recorrido de 5 × 3 posiciones, una por minuto
    val dx = ((now.minute % 5) - 2) * 14
    val dy = ((now.minute / 5 % 3) - 1) * 14
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(OakLight, Oak, OakDeep)))
            .drawWithCache {
                val grain = oakGrain(size.width, size.height)
                onDrawBehind {
                    grain.forEach { (path, color, width) -> drawPath(path, color, style = Stroke(width)) }
                }
            }
            .background(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.32f)), radius = 1500f))
            .pointerInput(Unit) { detectTapGestures { onWake() } }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(dx.dp, dy.dp)) {
            Text(
                "${now.toLocalDate().weekdayName()}, ${now.dayOfMonth} de ${now.month.getDisplayName(DateStyle.FULL, Spanish)}",
                style = saver(40, FontWeight.SemiBold, Soft)
            )
            Text(
                now.format(HourMinute),
                style = saver(290, FontWeight.Normal, Cream).copy(letterSpacing = (-6).sp, fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(top = 4.dp)
            )
            nextToday(state.content?.events.orEmpty(), now)?.let { e ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp).widthIn(max = 1300.dp)) {
                    Box(Modifier.size(16.dp).background(parseColor(e.calendar_color, Soft), CircleShape).border(2.dp, Cream.copy(alpha = 0.5f), CircleShape))
                    Text(
                        "${eventWhen(e, now)}  ·  ${e.title}",
                        style = saver(38, FontWeight.SemiBold, Cream),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 20.dp)
                    )
                }
            }
            Box(Modifier.padding(top = 48.dp).width(120.dp).height(2.dp).background(Cream.copy(alpha = 0.35f), CircleShape))
            state.forecast?.let { f ->
                val current = f.current ?: return@let
                val i = f.daily?.time?.indexOf(now.toLocalDate().toString()) ?: -1
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    modifier = Modifier.padding(top = 56.dp)
                ) {
                    WeatherIcon(current.weather_code, current.is_day == 1, size = 96, colorFilter = ColorFilter.tint(Cream))
                    Text(current.temperature_2m.degrees(), style = saver(84, FontWeight.SemiBold, Cream))
                    Column {
                        Text(weatherText(current.weather_code), style = saver(30, FontWeight.SemiBold, Soft), maxLines = 1)
                        if (i >= 0) {
                            Text(
                                "Máx ${f.daily?.temperature_2m_max?.getOrNull(i).degrees()}   Mín ${f.daily?.temperature_2m_min?.getOrNull(i).degrees()}",
                                style = saver(30, FontWeight.SemiBold, Soft),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Las aguas del roble: vetas largas y casi horizontales que ondulan despacio y, en el centro, unas llamas (los arcos
 * del corte de la madera) muy abiertas. Crema y negro casi transparentes, para que se intuyan sin distraer. Siempre
 * las mismas (semilla fija); se calculan una vez por tamaño de pantalla.
 */
private fun oakGrain(w: Float, h: Float): List<Triple<Path, Color, Float>> {
    val rnd = Random(1291)
    val out = mutableListOf<Triple<Path, Color, Float>>()
    val lines = 110
    for (i in 0 until lines) {
        val base = h * (i + rnd.nextFloat() * 0.6f) / lines
        // Cerca del centro las vetas se abren en arco (la «llama» del roble)
        val flame = kotlin.math.exp(-((base - h * 0.55f) / (h * 0.22f)).let { it * it }) * h * 0.09f
        val a1 = 2f + rnd.nextFloat() * 6f; val f1 = 0.6f + rnd.nextFloat() * 1.2f; val p1 = rnd.nextFloat() * 6.28f
        val a2 = 1f + rnd.nextFloat() * 3f; val f2 = 3f + rnd.nextFloat() * 4f; val p2 = rnd.nextFloat() * 6.28f
        val path = Path()
        var x = -20f
        while (x <= w + 20f) {
            val t = x / w
            val arch = flame * kotlin.math.exp(-((t - 0.5f) / 0.28f).let { it * it })
            val y = base - arch + a1 * kotlin.math.sin(t * 6.28f * f1 + p1) + a2 * kotlin.math.sin(t * 6.28f * f2 + p2)
            if (x < 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += 24f
        }
        val light = rnd.nextFloat() < 0.55f
        val alpha = if (light) 0.04f + rnd.nextFloat() * 0.06f else 0.08f + rnd.nextFloat() * 0.11f
        out += Triple(path, (if (light) Cream else Color.Black).copy(alpha = alpha), 0.8f + rnd.nextFloat() * (if (rnd.nextFloat() < 0.12f) 3.5f else 1.4f))
    }
    return out
}

/** Los colores de la casa: roble oscuro, crema y negro. */
private val OakLight = Color(0xFF7A5A3F)
private val Oak = Color(0xFF664B32)
private val OakDeep = Color(0xFF473221)
private val Cream = Color(0xFFF0DFC2)
private val Soft = Color(0xFFE0CBA8)

private fun saver(size: Int, weight: FontWeight, color: Color) =
    TextStyle(fontFamily = InterDisplay, fontSize = size.sp, lineHeight = (size * 1.1f).sp, fontWeight = weight, color = color)

/**
 * La cita de hoy que toca enseñar: la que está en marcha o la siguiente con hora; si no queda ninguna, una de todo el
 * día. null si hoy ya no hay nada.
 */
private fun nextToday(events: List<Event>, now: LocalDateTime): Event? {
    val today = now.toLocalDate()
    val todays = events.filter { runCatching { it.touches(today) }.getOrDefault(false) }
    return todays.filter { !it.all_day && !(it.end ?: it.at).isBefore(now) }.minByOrNull { it.at }
        ?: todays.firstOrNull { it.all_day && !it.isPast(now) }
}

private fun Event.touches(day: LocalDate): Boolean {
    val start = at.toLocalDate()
    val last = (end?.let { if (all_day) it.minusSeconds(1) else it } ?: at).toLocalDate()
    return !day.isBefore(start) && !day.isAfter(last)
}

/** «17:30», «Ahora» si ya ha empezado, o «Todo el día». */
private fun eventWhen(e: Event, now: LocalDateTime): String = when {
    e.all_day -> "Todo el día"
    !e.at.isAfter(now) -> "Ahora"
    else -> e.at.format(HourMinute)
}
