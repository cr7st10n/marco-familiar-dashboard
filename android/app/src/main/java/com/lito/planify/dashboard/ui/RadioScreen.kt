package com.lito.planify.dashboard.ui

import android.content.Context
import android.media.AudioManager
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lito.planify.dashboard.radio.RadioPlayer
import com.lito.planify.dashboard.radio.RadioStatus
import com.lito.planify.dashboard.radio.Station
import com.lito.planify.dashboard.radio.Stations
import com.lito.planify.dashboard.ui.theme.Palette
import com.lito.planify.dashboard.ui.theme.Type

/**
 * La radio: las emisoras en botones grandes (un toque y suena) y, a la derecha, lo que suena, ▶/⏹ y el volumen.
 * Sigue sonando al cambiar de pestaña; se para sola con el reloj nocturno.
 */
@Composable
fun RadioScreen() {
    val context = LocalContext.current
    val radio by RadioPlayer.state.collectAsState()
    ScreenPadding {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            // Las emisoras, de 2 en 2
            Column(Modifier.weight(1.6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Stations.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        row.forEach { st ->
                            val on = radio.station?.id == st.id && radio.status != RadioStatus.Stopped
                            StationButton(st, on, Modifier.weight(1f).fillMaxHeight()) {
                                if (on) RadioPlayer.stop() else RadioPlayer.play(context, st)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            NowPlaying(radio.station, radio.status, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun StationButton(st: Station, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = Color(st.color)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(if (on) color.copy(alpha = 0.14f) else Palette.Card, RoundedCornerShape(36.dp))
            .border(if (on) 4.dp else 1.dp, if (on) color else Palette.CardBorder, RoundedCornerShape(36.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 32.dp)
    ) {
        Box(Modifier.size(72.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (on) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(44.dp))
        }
        Text(st.name, style = Type.Large.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, modifier = Modifier.padding(start = 24.dp))
    }
}

@Composable
private fun NowPlaying(station: Station?, status: RadioStatus, modifier: Modifier) {
    val context = LocalContext.current
    Panel(modifier) {
        CardHeader("Radio", Icons.Outlined.Radio, station?.let { Color(it.color) } ?: Palette.Accent)
        Spacer(Modifier.weight(1f))
        val playing = station != null && status != RadioStatus.Stopped
        Text(
            if (playing) station!!.name else "Elige una emisora",
            style = Type.Title.copy(fontWeight = FontWeight.SemiBold, color = if (playing) Palette.Ink else Palette.InkMuted),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        )
        Text(
            when (status) {
                RadioStatus.Connecting -> "Conectando…"
                RadioStatus.Playing -> "● En directo"
                RadioStatus.Error -> "No se puede conectar. Prueba otra vez en un rato."
                RadioStatus.Stopped -> if (station != null) "Parada" else "Toca una para que suene"
            },
            style = Type.Body.copy(color = when (status) { RadioStatus.Playing -> Palette.Online; RadioStatus.Error -> Palette.Accent; else -> Palette.InkSoft }),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
        // ⏹ si suena; ▶ vuelve a poner la última
        if (station != null) {
            Box(Modifier.fillMaxWidth().padding(top = 28.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(120.dp).background(Color(station.color), CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (playing) RadioPlayer.stop() else RadioPlayer.play(context, station)
                        },
                    contentAlignment = Alignment.Center
                ) { Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "Parar" else "Poner", tint = Color.White, modifier = Modifier.size(72.dp)) }
            }
        }
        Spacer(Modifier.weight(1f))
        VolumeSlider()
    }
}

/** El volumen de la tablet (el de la música, que es el de la radio). */
@Composable
private fun VolumeSlider() {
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
            colors = SliderDefaults.colors(thumbColor = Palette.Accent, activeTrackColor = Palette.Accent, inactiveTrackColor = Palette.Line),
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp)
        )
        Icon(Icons.Outlined.VolumeUp, "Subir", tint = Palette.InkSoft, modifier = Modifier.size(40.dp))
    }
}
