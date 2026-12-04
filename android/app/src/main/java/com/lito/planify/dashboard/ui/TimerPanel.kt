package com.lito.planify.dashboard.ui

import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.planify.dashboard.data.CountdownTimer
import com.lito.planify.dashboard.data.Timers
import com.lito.planify.dashboard.data.countdownLabel
import com.lito.planify.dashboard.ui.theme.Palette
import com.lito.planify.dashboard.ui.theme.Type
import kotlinx.coroutines.delay

/** Lo que se puede hacer con los temporizadores (lo da el ViewModel). */
class TimerCallbacks(
    val onAdd: (minutes: Int, label: String) -> Unit = { _, _ -> },
    val onPause: (Long) -> Unit = {},
    val onResume: (Long) -> Unit = {},
    val onAddMinute: (Long) -> Unit = {},
    val onRemove: (Long) -> Unit = {},
    val onStopRinging: () -> Unit = {}
)

/** Cuánto suena como mucho si nadie lo para; el aviso se queda en pantalla. */
private const val RING_MILLIS = 120_000L

/**
 * La hora (epoch ms) para las cuentas atrás: cada segundo, justo al cambiar de segundo, mientras alguno esté en marcha;
 * sin ninguno, no se despierta.
 */
@Composable
fun rememberTimerNow(timers: List<CountdownTimer>): State<Long> {
    val running = timers.any { it.running }
    return produceState(System.currentTimeMillis(), running) {
        value = System.currentTimeMillis()
        while (running) {
            delay(1_000L - System.currentTimeMillis() % 1_000L)
            value = System.currentTimeMillis()
        }
    }
}

/**
 * El ⏱ de la barra lateral, encima del reloj. Con alguno en marcha, debajo lo que le queda al que acaba antes; sonando,
 * en rojo. Más bajo que los botones de arriba: la barra va justa de alto.
 */
@Composable
fun TimerRailItem(timers: List<CountdownTimer>, now: Long, open: Boolean, onClick: () -> Unit) {
    val ringing = timers.any { it.ringing(now) }
    val next = timers.filter { it.running }.minByOrNull { it.left(now) } ?: timers.minByOrNull { it.left(now) }
    val active = next != null
    val color = when {
        ringing -> Palette.Accent
        open || active -> Palette.Ink
        else -> Palette.InkMuted
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .size(width = 104.dp, height = 64.dp)
            .background(if (open || ringing) Palette.Card else Palette.Rail, RoundedCornerShape(24.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Icon(Icons.Outlined.Timer, contentDescription = "Temporizador", tint = color, modifier = Modifier.size(32.dp))
        Text(
            when {
                ringing -> "¡Ya!"
                next != null -> countdownLabel(next.left(now))
                else -> "Crono"
            },
            style = Type.Tiny.copy(fontSize = 15.sp, color = color, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, fontFeatureSettings = "tnum"),
            maxLines = 1
        )
    }
}

/**
 * La ventana de los temporizadores, encima de todo (como el aviso de una cita, sin Dialog: ver [EventOverlay]):
 * los que hay, con pausa, +1 min y quitar, y abajo para poner uno nuevo (nombre, botones rápidos y − / +).
 * Se cierra tocando fuera o en «Cerrar».
 */
@Composable
fun TimerOverlay(timers: List<CountdownTimer>, now: Long, actions: TimerCallbacks, onDismiss: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val close = {
        keyboard?.hide()
        onDismiss()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close)
    ) {
        Column(
            Modifier
                .width(1180.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .background(Palette.Card, RoundedCornerShape(36.dp))
                .padding(horizontal = 48.dp, vertical = 36.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Timer, contentDescription = null, tint = Palette.Ink, modifier = Modifier.size(44.dp))
                Text("Temporizadores", style = Type.Title.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 16.dp).weight(1f))
                SmallButton("Cerrar", onClick = close)
            }
            timers.forEach { timer ->
                TimerRow(timer, now, actions)
            }
            if (timers.size < Timers.MAX) {
                if (timers.isNotEmpty()) Hairline()
                NewTimer(actions.onAdd)
            } else {
                Text("Como mucho, ${Timers.MAX} a la vez: quita uno para poner otro.", style = Type.Small)
            }
        }
    }
}

/** Uno en marcha o en pausa: nombre, lo que le queda en grande y sus botones. */
@Composable
private fun TimerRow(timer: CountdownTimer, now: Long, actions: TimerCallbacks) {
    val ringing = timer.ringing(now)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (ringing) Palette.Accent.copy(alpha = 0.14f) else Palette.Background, RoundedCornerShape(26.dp))
            .padding(horizontal = 32.dp, vertical = 16.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(timer.label, style = Type.Body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    ringing -> "¡Se acabó el tiempo!"
                    timer.running -> "De ${countdownLabel(timer.totalMs)}"
                    else -> "En pausa · de ${countdownLabel(timer.totalMs)}"
                },
                style = Type.Small.copy(color = if (ringing) Palette.Accent else Palette.InkSoft)
            )
        }
        Text(
            if (ringing) "0:00" else countdownLabel(timer.left(now)),
            style = Type.Title.copy(
                fontSize = 64.sp,
                lineHeight = 70.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
                color = when {
                    ringing -> Palette.Accent
                    timer.running -> Palette.Ink
                    else -> Palette.InkMuted
                }
            ),
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.padding(horizontal = 28.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!ringing) {
                if (timer.running) SmallButton("Pausa") { actions.onPause(timer.id) } else SmallButton("Seguir", primary = true) { actions.onResume(timer.id) }
            }
            SmallButton("+1 min") { actions.onAddMinute(timer.id) }
            SmallButton(if (ringing) "Parar" else "Quitar", primary = ringing) { actions.onRemove(timer.id) }
        }
    }
}

/** Para poner uno nuevo: nombre opcional, los botones rápidos, − / + de minuto en minuto y «Empezar». */
@Composable
private fun NewTimer(onAdd: (Int, String) -> Unit) {
    var minutes by remember { mutableIntStateOf(10) }
    var label by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SectionLabel("Nuevo temporizador")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Timers.PRESETS.forEach { m ->
                Chip("$m min", selected = minutes == m, color = Palette.Ink, modifier = Modifier.weight(1f)) { minutes = m }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Field(label, { label = it.take(24) }, "Nombre (opcional)", Modifier.weight(1f), background = Palette.Background, onAction = { keyboard?.hide() })
            StepButton("−", enabled = minutes > 1) { minutes -= 1 }
            Text(
                if (minutes >= 60) "%d h %02d".format(minutes / 60, minutes % 60) else "$minutes min",
                style = Type.Body.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(130.dp)
            )
            StepButton("+", enabled = minutes < Timers.MAX_MINUTES) { minutes += 1 }
            PillButton("Empezar", primary = true) {
                keyboard?.hide()
                onAdd(minutes, label)
                label = ""
            }
        }
    }
}

/**
 * El aviso cuando acaba uno (o varios): encima de todo, también del reloj nocturno. «Parar» los para todos; «+1 min»,
 * ese vuelve a contar un minuto. Suena con [AlarmSound] mientras se ve.
 */
@Composable
fun TimerRingOverlay(ringing: List<CountdownTimer>, actions: TimerCallbacks) {
    if (ringing.isEmpty()) return
    AlarmSound(ringing.map { it.id }.toSet())
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            // Tocar fuera no lo cierra: hay que pararlo
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .width(1000.dp)
                .background(Palette.Card, RoundedCornerShape(40.dp))
                .padding(horizontal = 56.dp, vertical = 48.dp)
        ) {
            Text("⏰", style = Type.Title.copy(fontSize = 96.sp, lineHeight = 110.sp))
            ringing.forEach { timer ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        timer.label,
                        style = Type.Title.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    SmallButton("+1 min") { actions.onAddMinute(timer.id) }
                }
            }
            Text("¡Se acabó el tiempo!", style = Type.Large.copy(color = Palette.Accent, fontWeight = FontWeight.SemiBold))
            Box(Modifier.height(8.dp))
            PillButton("Parar", Modifier.fillMaxWidth(), primary = true, onClick = actions.onStopRinging)
        }
    }
}

/**
 * El sonido de alarma de Android (si no hay, el de notificación), en bucle hasta que se para o pasan [RING_MILLIS].
 * Vuelve a empezar si se suma otro que suena.
 *
 * Va por el canal **multimedia**, no por el de alarmas: el codec del marco cree que tiene auriculares enchufados (el
 * detector «sunxi Audio Jack» dice que sí aunque no hay conector), y con eso Android manda las alarmas a «altavoz +
 * auriculares», una ruta en la que el codec no enciende LINEOUT ni el amplificador (gpio SPK) y no se oye nada.
 * Multimedia y notificaciones sí suenan (comprobado en el marco el 04-12-2026). Su volumen es el de multimedia.
 */
@Composable
private fun AlarmSound(key: Set<Long>) {
    val context = LocalContext.current
    var done by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        delay(RING_MILLIS)
        done = true
    }
    if (done) return
    DisposableEffect(key) {
        val ringtone: Ringtone? = runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                isLooping = true
                play()
            }
        }.getOrNull()
        onDispose { runCatching { ringtone?.stop() } }
    }
}

/** Botón pequeño en píldora, para dentro de las filas. */
@Composable
private fun SmallButton(text: String, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(64.dp)
            .background(if (primary) Palette.Ink else Palette.Line, RoundedCornerShape(32.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 28.dp)
    ) {
        Text(text, style = Type.Small.copy(color = if (primary) Palette.Card else Palette.Ink, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(72.dp)
            .background(if (enabled) Palette.Background else Palette.Card, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) { Text(label, style = Type.Body.copy(color = if (enabled) Palette.Ink else Palette.InkMuted)) }
}

/**
 * Mientras hay temporizadores, la pantalla entera es la cuenta atrás: en grande el que acaba antes (o, si todos están en
 * pausa, el primero), con sus botones; debajo, los demás en pequeño. «Ver panel» la esconde un rato ([DashboardApp] la
 * vuelve a enseñar a los 2 minutos sin tocar); «Nuevo» y tocar uno de los pequeños abren la ventana de temporizadores.
 */
@Composable
fun TimerFullScreen(timers: List<CountdownTimer>, now: Long, clock: String, actions: TimerCallbacks, onHide: () -> Unit, onOpen: () -> Unit) {
    val main = timers.filter { it.running }.minByOrNull { it.left(now) } ?: timers.firstOrNull() ?: return
    val others = timers.filter { it.id != main.id }
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Background)
            // Tocar el fondo no hace nada (no pasa al panel de debajo)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 64.dp, vertical = 48.dp)
    ) {
        // Arriba: el icono y la hora; a la derecha, volver al panel
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            Icon(Icons.Outlined.Timer, contentDescription = null, tint = Palette.InkSoft, modifier = Modifier.size(48.dp))
            Text(clock, style = Type.Large.copy(color = Palette.InkSoft, fontFeatureSettings = "tnum"), modifier = Modifier.padding(start = 18.dp).weight(1f))
            if (timers.size < Timers.MAX) {
                SmallButton("Nuevo", onClick = onOpen)
                Box(Modifier.width(16.dp))
            }
            SmallButton("Ver panel", onClick = onHide)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.align(Alignment.Center).fillMaxWidth()) {
            Text(
                main.label,
                style = Type.Title.copy(fontSize = 64.sp, lineHeight = 72.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                countdownLabel(main.left(now)),
                style = Type.Clock.copy(
                    fontSize = 380.sp,
                    lineHeight = 380.sp,
                    letterSpacing = (-10).sp,
                    fontWeight = FontWeight.Normal,
                    fontFeatureSettings = "tnum",
                    color = if (main.running) Palette.Ink else Palette.InkMuted
                ),
                maxLines = 1
            )
            Text(
                if (main.running) "de ${countdownLabel(main.totalMs)}" else "En pausa",
                style = Type.Large.copy(color = if (main.running) Palette.InkSoft else Palette.Accent),
                modifier = Modifier.padding(bottom = 36.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                if (main.running) PillButton("Pausa", Modifier.width(260.dp)) { actions.onPause(main.id) }
                else PillButton("Seguir", Modifier.width(260.dp), primary = true) { actions.onResume(main.id) }
                PillButton("+1 min", Modifier.width(260.dp)) { actions.onAddMinute(main.id) }
                PillButton("Quitar", Modifier.width(260.dp)) { actions.onRemove(main.id) }
            }
        }
        // Abajo, los demás
        if (others.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.align(Alignment.BottomCenter)) {
                others.forEach { t ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(Palette.Card, RoundedCornerShape(32.dp))
                            .clickable(onClick = onOpen)
                            .padding(horizontal = 32.dp, vertical = 16.dp)
                    ) {
                        Text(t.label, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(260.dp))
                        Text(
                            countdownLabel(t.left(now)),
                            style = Type.Title.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum", color = if (t.running) Palette.Ink else Palette.InkMuted),
                            maxLines = 1,
                            modifier = Modifier.padding(start = 20.dp)
                        )
                    }
                }
            }
        }
    }
}
