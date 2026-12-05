package pl.ambif.ambify.features.calendar.data

import java.time.LocalDate
import pl.ambif.ambify.shared.CalendarColors
import pl.ambif.ambify.shared.Member

/** Who the person is, for "Twoje" and the gold ring of the count (kanwa 1b, B3). */
data class Viewer(val userId: String, val roleId: String?)

/** Whether an occurrence is for [viewer]: for everyone, chosen for them or their role, or theirs with nobody chosen. */
fun EventOccurrence.isFor(viewer: Viewer): Boolean {
    val v = values
    if (v.forAll) return true
    if (v.forWho.any { it.userId == viewer.userId || (it.roleId != null && it.roleId == viewer.roleId) }) return true
    return v.forWho.isEmpty() && (event.createdBy == viewer.userId || event.createdBy.isEmpty())
}

/** One bar in one week row: [lane] 0 is the lowest, [from]..[to] are column indexes (0 = first day of the week). */
data class BarPiece(val occurrence: EventOccurrence, val lane: Int, val from: Int, val to: Int)

/**
 * Bars of multi-day events (plansze 1c/1d/1e): at most two lanes (B — two thin bars). Where 3+ meet on a day, the
 * ones the person picked ([chosen]) go first, then the earliest to start (a tie: the longer one). A trip keeps its
 * lane through the whole row; the earlier start gets the lower lane.
 */
fun barPieces(days: List<CalendarDay>, chosen: List<String>): List<BarPiece> {
    val trips = days.flatMap { it.events }.filter { it.multiDay }.distinctBy { it.event.id to it.date }
    if (trips.isEmpty()) return emptyList()
    fun rank(o: EventOccurrence) = Triple(if (o.event.id in chosen) 0 else 1, o.start, -(o.end.toEpochDay() - o.start.toEpochDay()))
    val order = compareBy<EventOccurrence>({ rank(it).first }, { rank(it).second }, { rank(it).third }, { it.event.id })
    // Whole trips go on the bars (1e: "pasek przez wszystkie swoje dni"), in order, while no day gets more than two.
    val onBars = mutableSetOf<Pair<String, LocalDate>>()
    for (trip in trips.sortedWith(order)) {
        val key = trip.event.id to trip.date
        val full = days.any { day -> day.events.any { it.event.id to it.date == key } && day.events.count { it.multiDay && (it.event.id to it.date) in onBars } >= MAX_LANES }
        if (!full) onBars += key
    }
    val shownOn = days.map { day -> day.events.filter { it.multiDay && (it.event.id to it.date) in onBars }.map { it.event.id to it.date }.toSet() }
    val pieces = mutableListOf<BarPiece>()
    val lanes = mutableMapOf<Pair<String, LocalDate>, Int>()
    for (trip in trips.sortedWith(compareBy({ it.start }, { it.event.id }))) {
        val key = trip.event.id to trip.date
        val cols = days.indices.filter { key in shownOn[it] }
        if (cols.isEmpty()) continue
        val taken = pieces.filter { p -> cols.any { it in p.from..p.to } }.map { it.lane }.toSet()
        val lane = lanes.getOrPut(key) { (0 until MAX_LANES).firstOrNull { it !in taken } ?: 0 }
        // Contiguous runs of the shown days.
        var start = cols.first()
        var prev = start
        for (c in cols.drop(1) + Int.MAX_VALUE) {
            if (c != prev + 1) { pieces += BarPiece(trip, lane, start, prev); start = c }
            prev = c
        }
    }
    return pieces
}

/** Trips meeting on [day]: the day list shows the "na pasku" squares when there are 3 or more (1e). */
fun tripsOn(day: CalendarDay): List<EventOccurrence> =
    day.events.filter { it.multiDay }.sortedWith(compareBy({ it.start }, { -(it.end.toEpochDay() - it.start.toEpochDay()) }, { it.event.id }))

const val MAX_LANES = 2

/** A member's colour index: chosen for the circle, else by the order of joining (Ola, Adam, Zosia, Kuba…). */
fun CalendarData.colorOf(memberId: String?, members: List<Member>): Int {
    colors.firstOrNull { it.userId == memberId }?.let { return it.color }
    val index = members.sortedBy { it.joinedAt ?: 0 }.indexOfFirst { it.id == memberId }
    return if (index < 0) CalendarColors.EVERYONE else index % CalendarColors.COUNT
}

/** The colour of an occurrence: by its people (everyone = sand) or by its category (none = sand). */
fun CalendarData.colorOf(occurrence: EventOccurrence, members: List<Member>, byCategory: Boolean): Int {
    if (byCategory) return category(occurrence.values.categoryId)?.color ?: CalendarColors.EVERYONE
    if (occurrence.values.forAll) return CalendarColors.EVERYONE
    val people = CalendarFilter.peopleOf(occurrence, members)
    return if (people.isEmpty()) CalendarColors.EVERYONE else colorOf(people.first().id, members)
}

fun CalendarData.colorOf(activity: ActivityOccurrence, members: List<Member>): Int =
    colorOf(students.firstOrNull { it.id == activity.activity.studentId }?.memberId, members)
