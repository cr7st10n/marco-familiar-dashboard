package com.lito.planify.dashboard.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
 * Salvapantallas (tras un minuto sin tocar): sobre negro y con la letra de Apple (Inter Display), la fecha, la hora
 * muy grande y fina, la próxima cita de hoy (si queda alguna) y el tiempo de ahora con la máxima y la mínima.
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
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { onWake() } }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(dx.dp, dy.dp)) {
            Text(
                "${now.toLocalDate().weekdayName()}, ${now.dayOfMonth} de ${now.month.getDisplayName(DateStyle.FULL, Spanish)}",
                style = saver(36, FontWeight.Medium, Soft)
            )
            Text(
                now.format(HourMinute),
                style = saver(290, FontWeight.Thin, Color.White).copy(letterSpacing = (-6).sp, fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(top = 4.dp)
            )
            nextToday(state.content?.events.orEmpty(), now)?.let { e ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp).widthIn(max = 1300.dp)) {
                    Box(Modifier.size(16.dp).background(parseColor(e.calendar_color, Soft), CircleShape))
                    Text(
                        "${eventWhen(e, now)}  ·  ${e.title}",
                        style = saver(36, FontWeight.Light, Color.White),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 20.dp)
                    )
                }
            }
            state.forecast?.let { f ->
                val current = f.current ?: return@let
                val i = f.daily?.time?.indexOf(now.toLocalDate().toString()) ?: -1
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    modifier = Modifier.padding(top = 64.dp)
                ) {
                    WeatherIcon(current.weather_code, current.is_day == 1, size = 96)
                    Text(current.temperature_2m.degrees(), style = saver(80, FontWeight.Light, Color.White))
                    Column {
                        Text(weatherText(current.weather_code), style = saver(28, FontWeight.Medium, Soft), maxLines = 1)
                        if (i >= 0) {
                            Text(
                                "Máx ${f.daily?.temperature_2m_max?.getOrNull(i).degrees()}   Mín ${f.daily?.temperature_2m_min?.getOrNull(i).degrees()}",
                                style = saver(28, FontWeight.Light, Soft),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private val Soft = Color(0xFF9A9A9F)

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
