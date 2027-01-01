package com.lito.planify.dashboard.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.School
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import com.lito.planify.dashboard.data.Event
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.planify.dashboard.UiState
import com.lito.planify.dashboard.ui.theme.Palette
import com.lito.planify.dashboard.ui.theme.Type
import java.time.LocalDate
import kotlinx.coroutines.delay

enum class Page(val label: String, val icon: ImageVector) {
    Today("Hoy", Icons.Outlined.Today),
    School("Cole", Icons.Outlined.School),
    Calendar("Calendario", Icons.Outlined.CalendarMonth),
    Weather("Tiempo", Icons.Outlined.Thermostat),
    Energy("Energía", Icons.Outlined.Bolt),
    Home("Casa y energía", Icons.Outlined.Home),
    Tasks("Tareas", Icons.Outlined.Checklist),
    Kitchen("Aparatos", Icons.Outlined.Kitchen),
    Radio("Radio", Icons.Outlined.Radio),
    Settings("Ajustes", Icons.Outlined.Settings)
}

/** Nombre corto bajo el icono de la barra lateral. */
private val Page.shortLabel: String
    get() = when (this) {
        Page.Home -> "Casa"
        else -> label
    }

/**
 * Casa y energía solo con datos de Home Assistant (calendarios de la familia); Cocina, con los electrodomésticos
 * configurados en el servidor; el resto, siempre.
 */
private fun Page.available(state: UiState) = when (this) {
    Page.Energy -> false // de momento dentro de «Casa y energía»
    Page.Home -> state.shopping?.casa != null || state.energy != null
    Page.Kitchen -> state.shopping?.cocina != null || state.shopping?.casa?.termo != null
    Page.School -> state.shopping?.trayecto != null
    else -> true
}

/** Acciones que dependen de la actividad (pantalla, quiosco, ajustes de Android). */
class DashboardActions(
    val sleep: () -> Unit,
    val openWifi: () -> Unit,
    val openSettings: () -> Unit,
    val powerMenu: () -> Unit,
)

private const val IDLE_MILLIS = 120_000L
private const val SAVER_MILLIS = 60_000L

/** Solape entre las líneas del reloj lateral: deja la distancia entre las cifras en el interlineado (52). */
private val RAIL_CLOCK_OVERLAP = (-30).dp

@Composable
fun DashboardApp(
    state: UiState,
    actions: DashboardActions,
    onLogin: (String, String) -> Unit,
    onLoadWeek: (LocalDate) -> Unit,
    onSync: () -> Unit,
    settings: SettingsCallbacks,
    onPeek: () -> Unit,
    chores: ChoreCallbacks,
    home: HomeCallbacks = HomeCallbacks(),
    timers: TimerCallbacks = TimerCallbacks(),
    onScreensaver: (Boolean) -> Unit = {}
) {
    // Modo noche: los colores oscuros siguen al ajuste y, en automático, a la hora (state.now cambia cada minuto)
    val dark = nightTheme(state.themeMode, state.now, state.forecast)
    SideEffect { Palette.dark = dark }
    var page by remember { mutableStateOf(Page.Today) }
    var lastTouch by remember { mutableLongStateOf(0L) }
    /** Cita abierta en el aviso ([EventOverlay]); se cierra sola al volver a Hoy por inactividad. */
    var shownEvent by remember { mutableStateOf<Event?>(null) }
    /** Ventana de los temporizadores abierta (el ⏱ de la barra lateral). */
    var timersOpen by remember { mutableStateOf(false) }
    val timerNow by rememberTimerNow(state.timers)
    val ringing = state.timers.filter { it.ringing(timerNow) }
    /** La cuenta atrás a pantalla completa, escondida con «Ver panel» (vuelve a los 2 minutos sin tocar). */
    var timerHidden by remember { mutableStateOf(false) }
    // Al poner uno nuevo, se ve la cuenta atrás y se cierra la ventana
    val timerActions = remember(timers) {
        TimerCallbacks(
            onAdd = { minutes, label ->
                timers.onAdd(minutes, label)
                timersOpen = false
                timerHidden = false
            },
            onPause = timers.onPause,
            onResume = timers.onResume,
            onAddMinute = timers.onAddMinute,
            onRemove = timers.onRemove,
            onStopRinging = timers.onStopRinging
        )
    }

    // Tras 2 minutos sin tocar se vuelve a Hoy.
    LaunchedEffect(page, lastTouch) {
        if (page == Page.Today) return@LaunchedEffect
        delay(IDLE_MILLIS)
        page = Page.Today
    }
    // Tras 2 minutos sin tocar, el aviso de una cita también se cierra (en cualquier pestaña).
    LaunchedEffect(shownEvent, lastTouch) {
        if (shownEvent == null) return@LaunchedEffect
        delay(IDLE_MILLIS)
        shownEvent = null
    }
    // La ventana de los temporizadores también se cierra sola a los 2 minutos sin tocar (los temporizadores siguen).
    LaunchedEffect(timersOpen, lastTouch) {
        if (!timersOpen) return@LaunchedEffect
        delay(IDLE_MILLIS)
        timersOpen = false
    }
    LaunchedEffect(timerHidden, lastTouch) {
        if (!timerHidden) return@LaunchedEffect
        delay(IDLE_MILLIS)
        timerHidden = false
    }
    // Salvapantallas: tras un minuto sin tocar (no de noche, ni con una cuenta atrás a la vista o un aviso abierto)
    val countdownShown = state.timers.isNotEmpty() && !timerHidden
    LaunchedEffect(lastTouch, state.night, countdownShown, timersOpen, shownEvent, state.token) {
        if (state.night || countdownShown || timersOpen || shownEvent != null || state.token == null) return@LaunchedEffect
        delay(SAVER_MILLIS)
        onScreensaver(true)
    }
    // Si acaba uno con el reloj nocturno, se enseña el dashboard (con su brillo) para que se vea el aviso.
    // Con el reloj nocturno (botón «Dormir» u horario) la radio se para: que no suene de noche sin nadie
    LaunchedEffect(state.night) { if (state.night) com.lito.planify.dashboard.radio.RadioPlayer.stop() }
    val anyRinging = ringing.isNotEmpty()
    LaunchedEffect(anyRinging) { if (anyRinging && state.night) onPeek() }
    // Es el launcher: "atrás" cierra el aviso o vuelve a Hoy, y nunca cierra la actividad.
    BackHandler {
        when {
            shownEvent != null -> shownEvent = null
            timersOpen -> timersOpen = false
            state.timers.isNotEmpty() && !timerHidden -> timerHidden = true
            else -> page = Page.Today
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Background)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        lastTouch = System.currentTimeMillis()
                    }
                }
            }
    ) {
        if (state.token == null) {
            LoginScreen(state, onLogin, actions.openWifi)
            return@Box
        }
        if (state.night) {
            NightScreen(state, onWake = {
                page = Page.Today
                onPeek()
            })
            TimerRingOverlay(ringing, timerActions)
            return@Box
        }
        CompositionLocalProvider(LocalShowEvent provides { shownEvent = it }) {
            // La barra lateral a la derecha, con el nombre bajo cada icono
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (page) {
                        // Con los calendarios de la familia, la portada nueva (por persona); con Planify, la de Lito
                        Page.Today -> if (state.ics) FamilyTodayScreen(state, onOpen = { page = it }) else TodayScreen(state, lastTouch)
                        // Con los calendarios de la familia, semanas en vertical como la portada; con Planify, la de Lito
                        Page.Calendar -> if (state.ics) FamilyCalendarScreen(state) else CalendarScreen(state, onLoadWeek)
                        Page.Weather -> WeatherScreen(state)
                        Page.Energy -> EnergyScreen(state)
                        // Prueba: Casa y Energía juntas (EnergyScreen y HomeScreen siguen por si se separan)
                        Page.Home -> HomeEnergyScreen(state, home)
                        Page.Tasks -> TasksScreen(state, chores)
                        Page.Kitchen -> KitchenScreen(state, home)
                        Page.Radio -> RadioScreen()
                        Page.School -> state.shopping?.trayecto?.let { CommuteScreen(it, state.now) }
                        Page.Settings -> SettingsScreen(state, actions, settings)
                    }
                }
                Rail(page, state, onSelect = { page = it }, onSync = onSync, onSleep = actions.sleep) {
                    // Con la cuenta atrás escondida, el ⏱ la vuelve a enseñar; si no, abre la ventana
                    TimerRailItem(state.timers, timerNow, open = timersOpen) {
                        if (state.timers.isNotEmpty() && timerHidden) timerHidden = false else timersOpen = !timersOpen
                    }
                }
            }
        }
        EventOverlay(shownEvent) { shownEvent = null }
        if (state.timers.isNotEmpty() && !timerHidden && ringing.isEmpty()) {
            TimerFullScreen(state.timers, timerNow, state.now.format(HourMinute), timerActions, onHide = { timerHidden = true }, onOpen = { timersOpen = true })
        }
        if (timersOpen) TimerOverlay(state.timers, timerNow, timerActions) { timersOpen = false }
        if (state.screensaver && !countdownShown && ringing.isEmpty()) {
            Screensaver(state, onWake = {
                page = Page.Today
                lastTouch = System.currentTimeMillis()
                onScreensaver(false)
            })
        }
        TimerRingOverlay(ringing, timerActions)
    }
}

@Composable
private fun Rail(current: Page, state: UiState, onSelect: (Page) -> Unit, onSync: () -> Unit, onSleep: () -> Unit, timer: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(136.dp)
            .fillMaxHeight()
            .background(Palette.Rail)
            .padding(vertical = 36.dp)
    ) {
        // Los botones arriba, en una columna que se desplaza arriba y abajo (caben todas las pestañas que haga falta);
        // la batería, el ⏱ y el reloj, fijos abajo. Un degradado avisa de que hay más botones por arriba o por abajo.
        val scroll = rememberScrollState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val radio by com.lito.planify.dashboard.radio.RadioPlayer.state.collectAsState()
            val onAir = radio.station?.takeIf { radio.status != com.lito.planify.dashboard.radio.RadioStatus.Stopped }
            Page.entries.filter { it != Page.Settings && it.available(state) }.forEach { page ->
                // La radio sonando: el icono del color de la emisora y su nombre debajo, para verlo desde cualquier pestaña
                if (page == Page.Radio && onAir != null) RailItem(onAir.name.substringBefore(' ').take(9), page.icon, page == current, tint = androidx.compose.ui.graphics.Color(onAir.color)) { onSelect(page) }
                else RailItem(page.shortLabel, page.icon, page == current) { onSelect(page) }
            }
            SyncItem(state.syncing, onSync)
            RailItem(Page.Settings.shortLabel, Page.Settings.icon, current == Page.Settings) { onSelect(Page.Settings) }
            RailItem("Dormir", Icons.Outlined.Bedtime, false, onClick = onSleep)
        }
            if (scroll.value > 0) RailFade(Modifier.align(Alignment.TopCenter), top = true)
            if (scroll.value < scroll.maxValue) RailFade(Modifier.align(Alignment.BottomCenter), top = false)
        }
        Spacer(Modifier.height(10.dp))
        // La batería de la tablet (si tiene) y el ⏱ de los temporizadores, justo encima del reloj
        BatteryRailItem()
        timer()
        Spacer(Modifier.height(6.dp))
        RailClock(state)
    }
}

/**
 * Sincronizar ahora. Gira mientras dura; el giro va con el reloj de fotogramas porque el marco tiene las animaciones
 * del sistema a 0 y Compose las respeta.
 */
@Composable
private fun SyncItem(syncing: Boolean, onSync: () -> Unit) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(syncing) {
        angle = 0f
        if (!syncing) return@LaunchedEffect
        val start = withFrameMillis { it }
        // Hacia la izquierda, como indica la flecha del icono
        while (true) withFrameMillis { angle = -((it - start) % 1000L) * 0.36f }
    }
    RailItem("Actualizar", Icons.Outlined.Sync, syncing, rotation = angle) { onSync() }
}

/** Degradado del color de la barra: hay más botones por ese lado (desplazar para verlos). */
@Composable
private fun RailFade(modifier: Modifier, top: Boolean) {
    val c = Palette.Rail
    Box(
        modifier.fillMaxWidth().height(48.dp).background(
            androidx.compose.ui.graphics.Brush.verticalGradient(if (top) listOf(c, c.copy(alpha = 0f)) else listOf(c.copy(alpha = 0f), c))
        )
    )
}

/** Botón de la barra lateral: el icono y su nombre debajo, en pequeño. */
@Composable
private fun RailItem(label: String, icon: ImageVector, selected: Boolean, rotation: Float = 0f, tint: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .size(width = 104.dp, height = 88.dp)
            .background(if (selected) Palette.Card else Palette.Rail, RoundedCornerShape(26.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Icon(icon, contentDescription = label, tint = tint ?: if (selected) Palette.Ink else Palette.InkMuted, modifier = Modifier.size(38.dp).rotate(rotation))
        Text(
            label,
            style = Type.Tiny.copy(fontSize = 15.sp, color = tint ?: if (selected) Palette.Ink else Palette.InkMuted, fontWeight = if (selected || tint != null) FontWeight.SemiBold else FontWeight.Medium),
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/** La hora, con horas y minutos en dos líneas. Debajo, solo si falla la sincronización, un aviso. */
@Composable
private fun RailClock(state: UiState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Horas y minutos en dos líneas con las mismas métricas, cifras tabulares e interlineado ajustado a la
        // altura de las cifras para que queden juntas. Las cifras que cambian se deslizan (RollingText).
        val hour = if (state.clockValid) "%02d".format(state.now.hour) else "--"
        val minute = if (state.clockValid) "%02d".format(state.now.minute) else "--"
        val style = Type.Title.copy(
            fontSize = 64.sp,
            lineHeight = 52.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-2).sp,
            fontFeatureSettings = "tnum",
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
        )
        // Cada línea es su propio texto (para animar sus cifras): se solapan para dejar el mismo interlineado de 52.
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(RAIL_CLOCK_OVERLAP)) {
            RollingText(hour, style)
            RollingText(minute, style.copy(color = Palette.InkSoft))
        }
        if (!state.online || !state.connected) {
            Text("Sin conexión", style = Type.Tiny.copy(color = Palette.Accent), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Botón en píldora. */
@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    background: Color = Palette.Card,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(84.dp)
            // Recortado a su forma, para que el efecto al pulsar no salga cuadrado
            .clip(RoundedCornerShape(42.dp))
            .background(
                when {
                    !enabled -> Palette.Line
                    primary -> Palette.Ink
                    else -> background
                },
                RoundedCornerShape(42.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 40.dp)
    ) {
        Text(text, style = Type.Body.copy(color = if (primary) Palette.Card else Palette.Ink), maxLines = 1)
    }
}

@Composable
fun ScreenPadding(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(start = 64.dp, end = 64.dp, top = 60.dp, bottom = 52.dp)) { content() }
}
