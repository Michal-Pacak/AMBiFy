package pl.ambif.ambify.features.timetable

import org.junit.Assert.assertEquals
import org.junit.Test

/** B-046 (plansza 4b): own reminder times are minutes underneath, shown in the biggest unit with Polish plurals. */
class ReminderTimeTest {
    @Test
    fun labelsUseTheBiggestUnitWithPlurals() {
        assertEquals("7 min", beforeLabel(7))
        assertEquals("90 min", beforeLabel(90))
        assertEquals("3 godz.", beforeLabel(180))
        assertEquals("1 dzień", beforeLabel(1440))
        assertEquals("2 dni", beforeLabel(2880))
        assertEquals("1 tydzień", beforeLabel(10080))
        assertEquals("2 tygodnie", beforeLabel(20160))
        assertEquals("4 tygodnie", beforeLabel(40320))
        assertEquals("30 dni", beforeLabel(43200))
    }

    @Test
    fun anOwnTimeOpensInItsUnit() {
        assertEquals(2 to ReminderUnit.WEEK, splitMinutes(20160))
        assertEquals(12 to ReminderUnit.MIN, splitMinutes(12))
        assertEquals(3 to ReminderUnit.DAY, splitMinutes(4320))
    }
}
