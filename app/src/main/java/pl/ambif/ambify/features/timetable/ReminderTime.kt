package pl.ambif.ambify.features.timetable

import pl.ambif.ambify.features.lists.plural

/** B-046 (0.8.1, plansza 4b): the units of an own reminder time ("Inne"); the data stays minutes. */
internal enum class ReminderUnit(val minutes: Int, val label: String) {
    MIN(1, "min"),
    HOUR(60, "godz."),
    DAY(24 * 60, "dni"),
    WEEK(7 * 24 * 60, "tyg."),
}

/** The ready times of the "Kiedy" grid (2 × 4 with "Inne"): 5, 15, 30, 45 min, 1 and 2 godz., 1 dzień. */
internal val ReminderPresets = listOf(5, 15, 30, 45, 60, 120, 24 * 60)

/** [minutes] as a number in the biggest unit that divides it: 20160 → 2 tyg., 90 → 90 min. */
internal fun splitMinutes(minutes: Int): Pair<Int, ReminderUnit> {
    val unit = ReminderUnit.entries.reversed().firstOrNull { minutes > 0 && minutes % it.minutes == 0 } ?: ReminderUnit.MIN
    return minutes / unit.minutes to unit
}

/** "7 min", "3 godz.", "1 dzień", "2 dni", "1 tydzień", "2 tygodnie", "5 tygodni" (followed by "przed"). */
internal fun beforeLabel(minutes: Int): String {
    val (n, unit) = splitMinutes(minutes)
    return when (unit) {
        ReminderUnit.WEEK -> "$n " + plural(n, "tydzień", "tygodnie", "tygodni")
        ReminderUnit.DAY -> if (n == 1) "1 dzień" else "$n dni"
        ReminderUnit.HOUR -> "$n godz."
        ReminderUnit.MIN -> "$n min"
    }
}

/** The short label of a ready time in the grid: "1 dzień" rather than "dzień wcześniej" (plansza 4b). */
internal fun presetLabel(minutes: Int): String = beforeLabel(minutes)
