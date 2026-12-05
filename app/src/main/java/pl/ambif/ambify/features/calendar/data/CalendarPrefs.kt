package pl.ambif.ambify.features.calendar.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import pl.ambif.ambify.shared.Member

@Serializable
enum class ColorBy { PEOPLE, CATEGORIES }

@Serializable
enum class CalendarViewKind { DAY, WEEK, MONTH, AGENDA }

/** The fixed types under "DODATKOWO" in "Pokaż" (plansza 2.1). */
@Serializable
enum class ExtraType { HOLIDAYS, BREAKS, ACTIVITIES }

/**
 * "Pokaż w kalendarzu" (plansza 2.1): what is hidden. Empty = everything, as at the first opening; afterwards the last
 * setting stays (decision 27.11). [NO_CATEGORY] stands for "bez kategorii".
 */
@Serializable
data class CalendarFilter(
    val hiddenPeople: Set<String> = emptySet(),
    val hiddenRoles: Set<String> = emptySet(),
    val hiddenCategories: Set<String> = emptySet(),
    val hiddenTypes: Set<ExtraType> = emptySet(),
) {
    /** The gold dot on the funnel (plansza 1b). */
    val active: Boolean get() = hiddenPeople.isNotEmpty() || hiddenRoles.isNotEmpty() || hiddenCategories.isNotEmpty() || hiddenTypes.isNotEmpty()

    fun showsPerson(member: Member?): Boolean = member == null || (member.id !in hiddenPeople && member.role.id !in hiddenRoles)

    /** An event shows when its category is not hidden and at least one of its people is shown. */
    fun shows(occurrence: EventOccurrence, members: List<Member>): Boolean {
        val category = occurrence.values.categoryId ?: NO_CATEGORY
        if (category in hiddenCategories) return false
        // Nobody known (e.g. just added offline, before the server named its creator): shown.
        return peopleOf(occurrence, members).let { people -> people.isEmpty() || people.any { showsPerson(it) } }
    }

    fun shows(activity: ActivityOccurrence, data: CalendarData, members: List<Member>): Boolean {
        if (ExtraType.ACTIVITIES in hiddenTypes) return false
        val memberId = data.students.firstOrNull { it.id == activity.activity.studentId }?.memberId
        return showsPerson(members.firstOrNull { it.id == memberId })
    }

    companion object {
        const val NO_CATEGORY = "-"

        /** Who an event is for: everyone, the chosen people and roles, or (none chosen) its creator. */
        fun peopleOf(occurrence: EventOccurrence, members: List<Member>): List<Member> {
            val values = occurrence.values
            if (values.forAll) return members
            val chosen = members.filter { member -> values.forWho.any { it.userId == member.id || (it.roleId != null && it.roleId == member.role.id) } }
            return chosen.ifEmpty { members.filter { it.id == occurrence.event.createdBy } }
        }
    }
}

/** Personal settings of the Calendar in one circle (plansza 2.3: "Osobiste"), kept on this phone. */
@Serializable
data class CalendarSettingsLocal(
    val colorBy: ColorBy = ColorBy.PEOPLE,
    val startView: CalendarViewKind = CalendarViewKind.MONTH,
    /** 1 = Monday, 7 = Sunday. */
    val weekStart: Int = 1,
    val filter: CalendarFilter = CalendarFilter(),
    /** "POZOSTALI · N ›" on the day list folded (B2: folded by default, the state remembered). */
    val othersFolded: Boolean = true,
    /** 1e: trips put on the bars by hand where 3+ multi-day events meet (at most 2 of them on a day). */
    val barTrips: List<String> = emptyList(),
)

object CalendarPrefs {
    private const val FILE = "calendar"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(context: Context, communityId: String): CalendarSettingsLocal =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(communityId, null)
            ?.let { runCatching { json.decodeFromString<CalendarSettingsLocal>(it) }.getOrNull() } ?: CalendarSettingsLocal()

    fun save(context: Context, communityId: String, settings: CalendarSettingsLocal) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(communityId, json.encodeToString(settings)) }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { clear() }
    }
}
