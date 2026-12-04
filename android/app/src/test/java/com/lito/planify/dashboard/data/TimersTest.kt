package com.lito.planify.dashboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimersTest {
    private val min = 60_000L
    private val t0 = 1_800_000_000_000L

    @Test
    fun addNamesAndCapsAtThree() {
        var list = Timers.add(emptyList(), 10, "  Horno ", t0)
        list = Timers.add(list, 5, "", t0)
        list = Timers.add(list, 5, "", t0)
        assertEquals(listOf("Horno", "Temporizador 1", "Temporizador 2"), list.map { it.label })
        assertEquals(3, list.map { it.id }.toSet().size)
        assertEquals(t0 + 10 * min, list[0].endsAt)
        // El cuarto no entra
        assertEquals(list, Timers.add(list, 1, "Otro", t0))
        // Al quitar el 1, el siguiente sin nombre reutiliza el número
        val again = Timers.add(Timers.remove(list, list[1].id), 1, "", t0)
        assertEquals("Temporizador 1", again.last().label)
    }

    @Test
    fun pauseAndResumeKeepTheTimeLeft() {
        val list = Timers.add(emptyList(), 10, "", t0)
        val id = list[0].id
        val paused = Timers.pause(list, id, t0 + 3 * min)
        assertFalse(paused[0].running)
        assertEquals(7 * min, paused[0].left(t0 + 60 * min))
        val resumed = Timers.resume(paused, id, t0 + 20 * min)
        assertEquals(t0 + 27 * min, resumed[0].endsAt)
    }

    @Test
    fun ringsWhenTimeIsUpAndOneMoreMinuteRestarts() {
        val list = Timers.add(emptyList(), 1, "", t0)
        val id = list[0].id
        assertFalse(list[0].ringing(t0 + min - 1))
        assertTrue(list[0].ringing(t0 + min))
        // Sonando, +1 min cuenta un minuto desde ahora
        val snoozed = Timers.addMinute(list, id, t0 + 5 * min)
        assertEquals(t0 + 6 * min, snoozed[0].endsAt)
        // En marcha, se suma a lo que queda
        assertEquals(t0 + 7 * min, Timers.addMinute(snoozed, id, t0 + 5 * min)[0].endsAt)
        // Sonando no se puede pausar
        assertEquals(list, Timers.pause(list, id, t0 + 2 * min))
    }

    @Test
    fun stopRingingRemovesOnlyTheFinishedOnes() {
        var list = Timers.add(emptyList(), 1, "A", t0)
        list = Timers.add(list, 10, "B", t0)
        assertEquals(listOf("B"), Timers.stopRinging(list, t0 + 2 * min).map { it.label })
    }

    @Test
    fun nextEndSkipsPausedAndFinished() {
        var list = Timers.add(emptyList(), 1, "A", t0)
        list = Timers.add(list, 10, "B", t0)
        list = Timers.add(list, 5, "C", t0)
        list = Timers.pause(list, list[2].id, t0)
        assertEquals(t0 + 10 * min, Timers.nextEnd(list, t0 + 2 * min))
        assertNull(Timers.nextEnd(Timers.remove(list, list[1].id), t0 + 2 * min))
    }

    @Test
    fun labelsRoundUp() {
        assertEquals("10:00", countdownLabel(10 * min))
        assertEquals("0:01", countdownLabel(1))
        assertEquals("0:00", countdownLabel(0))
        assertEquals("1:02:30", countdownLabel(62 * min + 30_000))
    }
}
