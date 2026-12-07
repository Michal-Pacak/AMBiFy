package pl.ambif.ambify.shared

import java.time.LocalDate
import kotlinx.serialization.Serializable

/**
 * Kalendarz (0.8.0, kanwa „AMBiFy · Kalendarz”). Phones keep their own copy and send changes made offline, like Lists:
 * POST [SYNC] with [CalendarSyncRequest]. Holidays and the MEN school year are computed on the phone ([PolishHolidays],
 * [SchoolYears]); the server sends only what people made (events, categories, colours) and the extra activities.
 */
object CalendarPaths {
    const val SYNC = "/calendar/sync"
}

/**
 * The 8 colours of people and categories, as indexes — reguła kolorów, plansza 1g (05.12): 0 niebieski, 1 różowy,
 * 2 zielony, 3 fioletowy, 4 koralowy, 5 limonkowy, 6 brązowy, 7 granatowy. The app holds the hues.
 */
object CalendarColors {
    const val COUNT = 8
    /** "Dla kogo: wszyscy" — silver, outside the 8 (plansza 1g, rule 3). */
    const val EVERYONE = -1
    /** "Bez kategorii" (sand) is not one of the 8. */
    const val NONE = -1
}

/** [EVENT]: an ordinary event. [SCHOOL_DAY_OFF]: "Dzień wolny w szkole" typed by an Owner/Admin (decision 04.12). */
@Serializable
enum class EventKind { EVENT, SCHOOL_DAY_OFF }

/** A role or one person: in "Dla kogo" and "Kto widzi". */
@Serializable
data class EventTarget(val roleId: String? = null, val userId: String? = null)

/**
 * What a person typed. Dates ISO (2026-11-27), times "19:30" (null when [allDay]). [endDate] after [startDate]:
 * a multi-day event. [forAll]: "Dla kogo: wszyscy"; else [forWho] (empty = the creator). [viewers] empty = the whole
 * circle sees it. [categoryId] null = "Bez kategorii". [reminders] are Premium (Feature.CALENDAR_REMINDERS).
 */
@Serializable
data class EventValues(
    val title: String,
    val kind: EventKind = EventKind.EVENT,
    val allDay: Boolean = false,
    val startDate: String,
    val startTime: String? = null,
    val endDate: String,
    val endTime: String? = null,
    val place: String? = null,
    val description: String? = null,
    val categoryId: String? = null,
    val forAll: Boolean = false,
    val forWho: List<EventTarget> = emptyList(),
    val viewers: List<EventTarget> = emptyList(),
    val recurrence: Recurrence = Recurrence(),
    val reminders: List<Reminder> = emptyList(),
)

/** One occurrence ([date] = its original start date) changed ([values]) or removed ([cancelled]): "Tylko to". */
@Serializable
data class OccurrenceException(val date: String, val cancelled: Boolean = false, val values: EventValues? = null)

/**
 * An event as the server keeps it. [pending]: added "po zatwierdzeniu", waiting for an Admin or the Owner (only its
 * creator and those who may approve see it). [deleted] rows come once so phones forget them. [sourceCircle]: C1, an
 * event shown from another circle (after 0.8.0; always null now).
 */
@Serializable
data class CalendarEvent(
    val id: String,
    val values: EventValues,
    val exceptions: List<OccurrenceException> = emptyList(),
    val createdBy: String,
    val createdByName: String = "",
    val createdAt: Long,
    val changedBy: String? = null,
    val changedAt: Long? = null,
    val pending: Boolean = false,
    val deleted: Boolean = false,
    val rev: Long = 0,
    val sourceCircle: String? = null,
)

/** A circle's category; [deleted] ones come once. Limit [Calendars.MAX_CATEGORIES]. */
@Serializable
data class CalendarCategory(
    val id: String,
    val name: String,
    val color: Int,
    val position: Int,
    val deleted: Boolean = false,
    val rev: Long = 0,
)

/** A member's colour, the same for the whole circle. */
@Serializable
data class PersonColor(val userId: String, val color: Int, val rev: Long = 0)

@Serializable
enum class CalendarChangeKind {
    CREATE_EVENT, EDIT_EVENT, DELETE_EVENT,
    /** "Tylko to": [CalendarChange.date] is the occurrence's original date. */
    EDIT_OCCURRENCE, DELETE_OCCURRENCE,
    /** "To i następne": the series ends the day before [CalendarChange.date]; EDIT_FROM goes on as [CalendarChange.newId]. */
    EDIT_FROM, DELETE_FROM,
    SAVE_CATEGORY, DELETE_CATEGORY,
    SET_PERSON_COLOR,
    /** The circle's voivodeship (winter holidays of the MEN calendar). */
    SET_REGION,
}

/**
 * One change made on a phone. [id] made by the phone (a change sent again is not done twice); [eventId] too for a new
 * event, so it is usable offline. [madeAt]: when the person did it.
 */
@Serializable
data class CalendarChange(
    val id: String,
    val kind: CalendarChangeKind,
    val madeAt: Long,
    val eventId: String? = null,
    val values: EventValues? = null,
    val date: String? = null,
    val newId: String? = null,
    val category: CalendarCategory? = null,
    val color: PersonColor? = null,
    val region: Region? = null,
)

@Serializable
data class CalendarSyncRequest(val since: Long = 0, val changes: List<CalendarChange> = emptyList())

/** A student of the circle for the school breaks ("Zosia, Kuba" on the break's line). */
@Serializable
data class CalendarStudent(val id: String, val name: String, val memberId: String? = null, val school: String = "")

/**
 * Everything newer than [CalendarSyncRequest.since]. [eventIds]: every event the person may see now (the phone forgets
 * the others). [activities] (extra activities with "Dodaj do kalendarza: Kalendarz kręgu"), [students] and [region]
 * come whole every time (they are small). [results] reuse the Lists' answer ([ChangeResult]).
 */
@Serializable
data class CalendarSyncResponse(
    val rev: Long,
    val results: List<ChangeResult> = emptyList(),
    val events: List<CalendarEvent> = emptyList(),
    val eventIds: List<String> = emptyList(),
    val categories: List<CalendarCategory> = emptyList(),
    val colors: List<PersonColor> = emptyList(),
    val activities: List<ExtraActivity> = emptyList(),
    val students: List<CalendarStudent> = emptyList(),
    val region: Region? = null,
)

object Calendars {
    const val MAX_TITLE = 200
    const val MAX_PLACE = 300
    const val MAX_DESCRIPTION = 4000
    // Michał 07.12: as many categories as colours — each category has its own colour.
    const val MAX_CATEGORIES = 8
    const val MAX_CATEGORY_NAME = 40
    const val MAX_REMINDERS = 10

    /** The starting categories of every circle (decision 27.11; 4 of them — Michał 07.12), each in its own colour. */
    val STARTING_CATEGORIES: List<Pair<String, Int>> = listOf(
        "Szkoła" to 0, "Sport" to 3, "Zdrowie" to 6, "Rodzina" to 2,
    )

    /** What is wrong with [values], in words for the person, or null. */
    fun refusal(values: EventValues): String? {
        val start = runCatching { LocalDate.parse(values.startDate) }.getOrNull() ?: return "Nieprawidłowa data początku."
        val end = runCatching { LocalDate.parse(values.endDate) }.getOrNull() ?: return "Nieprawidłowa data końca."
        val time = Regex("""([01]\d|2[0-3]):[0-5]\d""")
        return when {
            values.title.isBlank() -> "Wpisz tytuł."
            values.title.length > MAX_TITLE -> "Tytuł jest za długi."
            (values.place?.length ?: 0) > MAX_PLACE -> "Miejsce jest za długie."
            (values.description?.length ?: 0) > MAX_DESCRIPTION -> "Opis jest za długi."
            end.isBefore(start) -> "Koniec nie może być przed początkiem."
            !values.allDay && (values.startTime?.matches(time) != true || values.endTime?.matches(time) != true) ->
                "Podaj godziny początku i końca."
            !values.allDay && end == start && values.endTime!! < values.startTime!! -> "Koniec nie może być przed początkiem."
            values.reminders.size > MAX_REMINDERS -> "Za dużo przypomnień."
            values.recurrence.interval < 1 -> "Nieprawidłowe powtarzanie."
            else -> null
        }
    }

    /**
     * Start dates of [event]'s occurrences between [from] and [to]: from its rule ([Recurrences]), without the
     * cancelled ones; a multi-day occurrence counts when any of its days is in the range. Changed occurrences
     * ([OccurrenceException.values]) keep their original date here; the caller shows the changed values.
     */
    fun occurrences(
        event: CalendarEvent,
        from: LocalDate,
        to: LocalDate,
        schoolFree: (LocalDate) -> Boolean = { false },
    ): List<LocalDate> {
        val start = LocalDate.parse(event.values.startDate)
        val length = LocalDate.parse(event.values.endDate).toEpochDay() - start.toEpochDay()
        val cancelled = event.exceptions.filter { it.cancelled }.map { it.date }.toSet()
        return Recurrences.occurrences(start, event.values.recurrence, from.minusDays(length), to, schoolFree)
            .filter { it.toString() !in cancelled }
    }

    /** The rule of a series cut to end the day before [date] ("To i następne"); a count becomes an end date. */
    fun endBefore(recurrence: Recurrence, date: LocalDate): Recurrence {
        val last = date.minusDays(1)
        val end = recurrence.endDate?.let(LocalDate::parse)
        return recurrence.copy(endDate = (if (end != null && end.isBefore(last)) end else last).toString(), count = null)
    }
}

/** Polish public holidays and days off work (with Wigilia, a day off since 2025). */
object PolishHolidays {
    @Serializable
    data class Holiday(val date: String, val name: String)

    fun of(year: Int): List<Holiday> {
        val easter = easter(year)
        return listOf(
            LocalDate.of(year, 1, 1) to "Nowy Rok",
            LocalDate.of(year, 1, 6) to "Trzech Króli",
            easter to "Wielkanoc",
            easter.plusDays(1) to "Poniedziałek Wielkanocny",
            LocalDate.of(year, 5, 1) to "Święto Pracy",
            LocalDate.of(year, 5, 3) to "Święto Konstytucji 3 Maja",
            easter.plusDays(49) to "Zielone Świątki",
            easter.plusDays(60) to "Boże Ciało",
            LocalDate.of(year, 8, 15) to "Wniebowzięcie NMP",
            LocalDate.of(year, 11, 1) to "Wszystkich Świętych",
            LocalDate.of(year, 11, 11) to "Święto Niepodległości",
            LocalDate.of(year, 12, 24) to "Wigilia",
            LocalDate.of(year, 12, 25) to "Boże Narodzenie",
            LocalDate.of(year, 12, 26) to "Drugi dzień świąt",
        ).sortedBy { it.first }.map { Holiday(it.first.toString(), it.second) }
    }

    fun isHoliday(date: LocalDate): Boolean = of(date.year).any { it.date == date.toString() }

    /** Easter Sunday (Gregorian, the anonymous algorithm). */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }
}

/** Voivodeships: the winter holidays of the MEN calendar depend on them. */
@Serializable
enum class Region(val label: String) {
    DOLNOSLASKIE("dolnośląskie"), KUJAWSKO_POMORSKIE("kujawsko-pomorskie"), LUBELSKIE("lubelskie"),
    LUBUSKIE("lubuskie"), LODZKIE("łódzkie"), MALOPOLSKIE("małopolskie"), MAZOWIECKIE("mazowieckie"),
    OPOLSKIE("opolskie"), PODKARPACKIE("podkarpackie"), PODLASKIE("podlaskie"), POMORSKIE("pomorskie"),
    SLASKIE("śląskie"), SWIETOKRZYSKIE("świętokrzyskie"), WARMINSKO_MAZURSKIE("warmińsko-mazurskie"),
    WIELKOPOLSKIE("wielkopolskie"), ZACHODNIOPOMORSKIE("zachodniopomorskie"),
}

@Serializable
enum class BreakKind { CHRISTMAS, WINTER, EASTER, SUMMER }

/** A school break of the MEN calendar, [from]–[to] inclusive. */
@Serializable
data class SchoolBreak(val kind: BreakKind, val name: String, val from: String, val to: String)

/**
 * The school year calendars announced by MEN (Ministerstwo Edukacji Narodowej): breaks common to all schools, and
 * the winter holidays per voivodeship. A new school year is added here every year (MEN announces it in May).
 * Days off set by a school's head teacher are not here: an Owner/Admin types them ([EventKind.SCHOOL_DAY_OFF]).
 */
object SchoolYears {
    private class Year(
        val christmas: Pair<String, String>,
        val winter: Map<Region, Pair<String, String>>,
        val easter: Pair<String, String>,
        val summer: Pair<String, String>,
    )

    private fun winter(vararg turns: Pair<Pair<String, String>, List<Region>>): Map<Region, Pair<String, String>> =
        turns.flatMap { (dates, regions) -> regions.map { it to dates } }.toMap()

    /** By the year the school year starts in. */
    private val YEARS: Map<Int, Year> = mapOf(
        // MEN, 2026/2027 (kuratorium.waw.pl, 19.05.2026).
        2026 to Year(
            christmas = "2026-12-23" to "2026-12-31",
            winter = winter(
                ("2027-01-18" to "2027-01-31") to listOf(
                    Region.DOLNOSLASKIE, Region.LODZKIE, Region.OPOLSKIE, Region.PODKARPACKIE, Region.PODLASKIE, Region.SLASKIE,
                ),
                ("2027-02-01" to "2027-02-14") to listOf(Region.LUBELSKIE, Region.MAZOWIECKIE, Region.POMORSKIE, Region.SWIETOKRZYSKIE),
                ("2027-02-15" to "2027-02-28") to listOf(
                    Region.LUBUSKIE, Region.KUJAWSKO_POMORSKIE, Region.MALOPOLSKIE, Region.WARMINSKO_MAZURSKIE,
                    Region.WIELKOPOLSKIE, Region.ZACHODNIOPOMORSKIE,
                ),
            ),
            easter = "2027-03-25" to "2027-03-30",
            summer = "2027-06-26" to "2027-08-31",
        ),
    )

    /** The breaks of the school years overlapping [from]–[to]; winter holidays only when [region] is known. */
    fun breaks(region: Region?, from: LocalDate, to: LocalDate): List<SchoolBreak> =
        YEARS.values.flatMap { year ->
            listOfNotNull(
                SchoolBreak(BreakKind.CHRISTMAS, "Zimowa przerwa świąteczna", year.christmas.first, year.christmas.second),
                region?.let { year.winter[it] }?.let { SchoolBreak(BreakKind.WINTER, "Ferie zimowe", it.first, it.second) },
                SchoolBreak(BreakKind.EASTER, "Wiosenna przerwa świąteczna", year.easter.first, year.easter.second),
                SchoolBreak(BreakKind.SUMMER, "Wakacje", year.summer.first, year.summer.second),
            )
        }.filter { LocalDate.parse(it.to) >= from && LocalDate.parse(it.from) <= to }

    /** A school day without lessons by the MEN calendar or a holiday (for [Recurrence.skipSchoolFree]). */
    fun isFree(date: LocalDate, region: Region?): Boolean =
        PolishHolidays.isHoliday(date) || breaks(region, date, date).isNotEmpty()
}
