package com.lito.planify.dashboard.data

/**
 * Un temporizador de cuenta atrás (el ⏱ de la barra lateral). En marcha lleva la hora a la que acaba ([endsAt], epoch
 * ms), así sigue contando aunque se cierre la app o se apague la pantalla; en pausa, lo que le queda ([leftMs]).
 * Suena mientras está en marcha y su hora ya ha pasado, hasta que se para (se quita) o se le suma un minuto.
 */
data class CountdownTimer(
    val id: Long,
    val label: String,
    val totalMs: Long,
    val endsAt: Long? = null,
    val leftMs: Long = 0L
) {
    val running: Boolean get() = endsAt != null

    fun left(now: Long): Long = endsAt?.let { (it - now).coerceAtLeast(0L) } ?: leftMs

    fun ringing(now: Long): Boolean = endsAt != null && endsAt <= now
}

/** Las operaciones de los temporizadores, sin Android: devuelven la lista nueva (ver TimersTest). */
object Timers {
    /** Como mucho, tres a la vez. */
    const val MAX = 3

    /** Duraciones de los botones rápidos, en minutos. */
    val PRESETS = listOf(1, 5, 10, 15, 20, 30, 45, 60)

    /** Tope del − / +: 12 horas. */
    const val MAX_MINUTES = 12 * 60

    private const val MINUTE = 60_000L

    /** Añade uno en marcha; sin nombre, «Temporizador N» con el primer número libre. Con [MAX] ya, no hace nada. */
    fun add(list: List<CountdownTimer>, minutes: Int, label: String, now: Long): List<CountdownTimer> {
        if (list.size >= MAX || minutes <= 0) return list
        val name = label.trim().ifEmpty {
            val used = list.map { it.label }.toSet()
            "Temporizador ${(1..MAX + 1).first { "Temporizador $it" !in used }}"
        }
        val total = minutes.coerceAtMost(MAX_MINUTES) * MINUTE
        // El id, distinto aunque se creen dos en el mismo milisegundo
        val id = maxOf(now, (list.maxOfOrNull { it.id } ?: 0L) + 1)
        return list + CountdownTimer(id, name, total, endsAt = now + total)
    }

    fun pause(list: List<CountdownTimer>, id: Long, now: Long) = list.map {
        if (it.id == id && it.running && !it.ringing(now)) it.copy(endsAt = null, leftMs = it.left(now)) else it
    }

    fun resume(list: List<CountdownTimer>, id: Long, now: Long) = list.map {
        if (it.id == id && !it.running) it.copy(endsAt = now + it.leftMs, leftMs = 0L) else it
    }

    /** Un minuto más; si ya estaba sonando, vuelve a contar un minuto desde ahora (deja de sonar). */
    fun addMinute(list: List<CountdownTimer>, id: Long, now: Long) = list.map {
        when {
            it.id != id -> it
            it.ringing(now) -> it.copy(endsAt = now + MINUTE)
            it.running -> it.copy(endsAt = it.endsAt!! + MINUTE)
            else -> it.copy(leftMs = it.leftMs + MINUTE)
        }
    }

    fun remove(list: List<CountdownTimer>, id: Long) = list.filterNot { it.id == id }

    /** Los que están sonando, para pararlos todos de una vez. */
    fun stopRinging(list: List<CountdownTimer>, now: Long) = list.filterNot { it.ringing(now) }

    /** La próxima hora en que acaba uno (para la alarma que enciende la pantalla); null si no hay ninguno por acabar. */
    fun nextEnd(list: List<CountdownTimer>, now: Long): Long? = list.mapNotNull { it.endsAt }.filter { it > now }.minOrNull()
}

/** «4:05», «12:00» o, desde una hora, «1:02:30». Redondea hacia arriba: no dice 0:00 mientras queda algo. */
fun countdownLabel(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
