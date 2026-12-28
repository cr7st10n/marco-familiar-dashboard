package com.lito.planify.dashboard.ui

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.planify.dashboard.radio.RadioPlayer
import com.lito.planify.dashboard.radio.RadioStatus
import com.lito.planify.dashboard.radio.Station
import com.lito.planify.dashboard.radio.Stations
import com.lito.planify.dashboard.ui.theme.Palette
import com.lito.planify.dashboard.ui.theme.Type
import kotlin.math.sin

/**
 * La radio: las emisoras con su logo en grande (un toque y suena, otro toque la para) y, a la derecha, la que suena,
 * con unas barras que se mueven, ▶/⏹ y el volumen. Sigue sonando al cambiar de pestaña; se para con el reloj nocturno.
 */
@Composable
fun RadioScreen() {
    val context = LocalContext.current
    val radio by RadioPlayer.state.collectAsState()
    val onAir = radio.station?.takeIf { radio.status != RadioStatus.Stopped }
    ScreenPadding {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            // 3 arriba y 2 abajo
            Column(Modifier.weight(1.75f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                listOf(Stations.take(3), Stations.drop(3)).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        row.forEach { st ->
                            val on = onAir?.id == st.id
                            StationTile(st, on, if (on) radio.status else RadioStatus.Stopped, Modifier.weight(1f).fillMaxHeight()) {
                                if (on) RadioPlayer.stop() else RadioPlayer.play(context, st)
                            }
                        }
                    }
                }
            }
            NowPlaying(radio.station, radio.status, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Una emisora: su logo sobre blanco (se ve igual de día y de noche); la que suena, con el borde de su color. */
@Composable
private fun StationTile(st: Station, on: Boolean, status: RadioStatus, modifier: Modifier, onClick: () -> Unit) {
    val color = Color(st.color)
    val shape = RoundedCornerShape(36.dp)
    Box(
        modifier
            .shadow(if (on) 18.dp else 4.dp, shape, ambientColor = color, spotColor = color)
            .background(Color.White, shape)
            .border(if (on) 6.dp else 1.dp, if (on) color else Palette.CardBorder, shape)
            .clip(shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Image(
            painterResource(st.logo), st.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 44.dp)
        )
        if (on) {
            // Arriba a la derecha: «● EN DIRECTO» (o «Conectando…»)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.TopEnd).padding(14.dp).background(color, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                if (status == RadioStatus.Playing) Equalizer(Color.White, barWidth = 4.dp, height = 18.dp)
                Text(
                    when (status) { RadioStatus.Playing -> "EN DIRECTO"; RadioStatus.Error -> "SIN SEÑAL"; else -> "CONECTANDO…" },
                    style = Type.Tiny.copy(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp),
                    modifier = Modifier.padding(start = if (status == RadioStatus.Playing) 8.dp else 0.dp)
                )
            }
        }
    }
}

@Composable
private fun NowPlaying(station: Station?, status: RadioStatus, modifier: Modifier) {
    val context = LocalContext.current
    val playing = station != null && status != RadioStatus.Stopped
    val color = station?.let { Color(it.color) } ?: Palette.Accent
    Panel(modifier) {
        Text("RADIO", style = Type.Label.copy(color = color))
        Spacer(Modifier.weight(1f))
        // El logo grande de la que suena (o de la última); sin ninguna, un aviso
        Box(
            Modifier.fillMaxWidth().height(200.dp).background(Color.White, RoundedCornerShape(32.dp)).border(1.dp, Palette.CardBorder, RoundedCornerShape(32.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (station != null) Image(painterResource(station.logo), station.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(28.dp))
            else Text("📻", style = Type.Huge.copy(fontSize = 96.sp, lineHeight = 110.sp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (status == RadioStatus.Playing) Equalizer(color, barWidth = 6.dp, height = 28.dp, modifier = Modifier.padding(end = 12.dp))
            Text(
                when {
                    station == null -> "Toca una emisora"
                    status == RadioStatus.Playing -> "En directo"
                    status == RadioStatus.Connecting -> "Conectando…"
                    status == RadioStatus.Error -> "No se puede conectar"
                    else -> "Parada"
                },
                style = Type.Large.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = when (status) { RadioStatus.Playing -> color; RadioStatus.Error -> Palette.Accent; else -> Palette.InkSoft }
                ),
                textAlign = TextAlign.Center
            )
        }
        // ⏹ si suena; ▶ vuelve a poner la última
        if (station != null) {
            Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(128.dp).shadow(12.dp, CircleShape, ambientColor = color, spotColor = color).background(color, CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (playing) RadioPlayer.stop() else RadioPlayer.play(context, station)
                        },
                    contentAlignment = Alignment.Center
                ) { Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "Parar" else "Poner", tint = Color.White, modifier = Modifier.size(76.dp)) }
            }
        }
        Spacer(Modifier.weight(1f))
        VolumeSlider(color)
        Text("Se apaga sola al dormir", style = Type.Tiny.copy(color = Palette.InkMuted), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** Cuatro barras que suben y bajan mientras suena (con el reloj de fotogramas: el marco no tiene animaciones). */
@Composable
private fun Equalizer(color: Color, barWidth: Dp, height: Dp, modifier: Modifier = Modifier) {
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameMillis { t = it } }
    Row(modifier.height(height), horizontalArrangement = Arrangement.spacedBy(barWidth / 2), verticalAlignment = Alignment.Bottom) {
        listOf(0.0, 1.7, 3.1, 4.6).forEachIndexed { i, phase ->
            val f = 0.3f + 0.7f * ((sin(t / (180.0 + i * 40) + phase) + 1) / 2).toFloat()
            Box(Modifier.width(barWidth).fillMaxHeight(f).background(color, RoundedCornerShape(barWidth / 2)))
        }
    }
}

/** El volumen de la tablet (el de la música, que es el de la radio). */
@Composable
private fun VolumeSlider(color: Color) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(72.dp)) {
        Icon(Icons.Outlined.VolumeDown, "Bajar", tint = Palette.InkSoft, modifier = Modifier.size(40.dp))
        Slider(
            value = level,
            onValueChange = {
                level = it
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, it.toInt(), 0)
            },
            valueRange = 0f..max.toFloat(),
            steps = (max - 1).coerceAtLeast(0),
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = Palette.Line, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp)
        )
        Icon(Icons.Outlined.VolumeUp, "Subir", tint = Palette.InkSoft, modifier = Modifier.size(40.dp))
    }
}
