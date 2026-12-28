package com.lito.planify.dashboard.radio

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.lito.planify.dashboard.R

/** Una emisora de internet: nombre, color, logo y el enlace directo a su emisión. */
data class Station(val id: String, val name: String, val color: Long, val logo: Int, val url: String)

/** Las emisoras de la familia (enlaces públicos de cada emisora, probados en 2026-12). */
val Stations = listOf(
    Station("rac1", "RAC1", 0xFFE30613, R.drawable.radio_rac1, "https://playerservices.streamtheworld.com/api/livestream-redirect/RAC_1.mp3"),
    Station("catradio", "Catalunya Ràdio", 0xFFF2B400, R.drawable.radio_catradio, "https://shoutcast.ccma.cat/ccma/catalunyaradioHD.mp3"),
    Station("ser", "Cadena SER", 0xFF6B6B6B, R.drawable.radio_ser, "https://playerservices.streamtheworld.com/api/livestream-redirect/CADENASER.mp3"),
    Station("cope", "COPE", 0xFF123C8C, R.drawable.radio_cope, "https://net1-cope-rrcast.flumotion.com/cope/net1.mp3"),
    Station("marca", "Radio Marca", 0xFF0A6FD1, R.drawable.radio_marca, "https://playerservices.streamtheworld.com/api/livestream-redirect/RADIOMARCA_NACIONAL.mp3"),
)

enum class RadioStatus { Stopped, Connecting, Playing, Error }

data class RadioState(val station: Station? = null, val status: RadioStatus = RadioStatus.Stopped)

/**
 * El reproductor de la radio, uno para toda la app: sigue sonando aunque se cambie de pestaña. Si se corta la
 * emisión, reintenta solo unas cuantas veces. Se para con [stop] (también al pasar al reloj nocturno).
 */
object RadioPlayer {
    private val _state = MutableStateFlow(RadioState())
    val state: StateFlow<RadioState> = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var retries = 0

    private fun player(context: Context): ExoPlayer = player ?: run {
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent("Mozilla/5.0 (Linux; Android) MarcoFamiliar/1.0")
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true
            )
            .build()
            .also { p ->
                p.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) {
                            retries = 0
                            _state.value = _state.value.copy(status = RadioStatus.Playing)
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        val s = _state.value
                        if (s.station == null) return
                        if (playbackState == Player.STATE_BUFFERING && s.status != RadioStatus.Playing) {
                            _state.value = s.copy(status = RadioStatus.Connecting)
                        }
                        // Una emisión en directo no debería acabar: si acaba, se vuelve a conectar
                        if (playbackState == Player.STATE_ENDED) retry()
                    }

                    override fun onPlayerError(error: PlaybackException) = retry()
                })
                player = p
            }
    }

    /** Pone una emisora (si ya sonaba esa, no hace nada). */
    fun play(context: Context, station: Station) {
        val s = _state.value
        if (s.station?.id == station.id && s.status in setOf(RadioStatus.Playing, RadioStatus.Connecting)) return
        handler.removeCallbacksAndMessages(null)
        retries = 0
        _state.value = RadioState(station, RadioStatus.Connecting)
        start(player(context), station)
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        player?.run { stop(); clearMediaItems() }
        _state.value = RadioState(_state.value.station, RadioStatus.Stopped)
    }

    private fun start(p: ExoPlayer, station: Station) {
        p.setMediaItem(MediaItem.fromUri(station.url))
        p.prepare()
        p.playWhenReady = true
    }

    private fun retry() {
        val s = _state.value
        val p = player ?: return
        val station = s.station ?: return
        if (s.status == RadioStatus.Stopped) return
        if (retries >= MAX_RETRIES) {
            p.stop()
            _state.value = s.copy(status = RadioStatus.Error)
            return
        }
        retries++
        _state.value = s.copy(status = RadioStatus.Connecting)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ if (_state.value.status != RadioStatus.Stopped) start(p, station) }, RETRY_MILLIS)
    }

    private const val MAX_RETRIES = 5
    private const val RETRY_MILLIS = 5_000L
}
