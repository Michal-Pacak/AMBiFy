package pl.ambif.ambify.modules.timetable

import android.content.Context
import androidx.core.content.edit
import pl.ambif.ambify.shared.Student

/**
 * B-022: which student Plan lekcji opens on. First the student linked to the account using this phone (Filip sees
 * Filip), then the one last picked on this phone (kept for good, per community), and only then the first on the list.
 */
object StudentChoice {
    private const val FILE = "timetable"
    private const val KEY = "student_"

    fun pick(students: List<Student>, myMemberId: String?, saved: String?): Student? =
        students.firstOrNull { myMemberId != null && it.memberId == myMemberId }
            ?: students.firstOrNull { it.id == saved }
            ?: students.firstOrNull()

    fun saved(context: Context, communityId: String): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY + communityId, null)

    fun save(context: Context, communityId: String, studentId: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(KEY + communityId, studentId) }
    }
}
