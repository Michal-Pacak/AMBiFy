package pl.ambif.ambify.server.calendar

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

// Mirrors of the tables created by V022__calendar.sql (the SQL file is the source of truth).

object CalendarRevs : Table("calendar_revs") {
    val organizationId = text("organization_id")
    val rev = long("rev")
    override val primaryKey = PrimaryKey(organizationId)
}

object CalendarEvents : Table("calendar_events") {
    val id = text("id")
    val organizationId = text("organization_id")
    val kind = text("kind")
    val values = text("event_values")
    val exceptions = text("exceptions")
    val createdBy = text("created_by")
    val createdAt = long("created_at")
    val changedBy = text("changed_by").nullable()
    val changedAt = long("changed_at").nullable()
    val pending = bool("pending")
    val requestId = text("request_id").nullable()
    val sourceOrganizationId = text("source_organization_id").nullable()
    val deleted = bool("deleted")
    val rev = long("rev")
    override val primaryKey = PrimaryKey(id)
}

object CalendarCategories : Table("calendar_categories") {
    val id = text("id")
    val organizationId = text("organization_id")
    val name = text("name")
    val color = integer("color")
    val position = integer("position")
    val deleted = bool("deleted")
    val rev = long("rev")
    override val primaryKey = PrimaryKey(id)
}

object CalendarPersonColors : Table("calendar_person_colors") {
    val organizationId = text("organization_id")
    val userId = text("user_id")
    val color = integer("color")
    val rev = long("rev")
    override val primaryKey = PrimaryKey(organizationId, userId)
}

object CalendarSettings : Table("calendar_settings") {
    val organizationId = text("organization_id")
    val region = text("region").nullable()
    val acceptOthers = text("accept_others")
    val rev = long("rev")
    override val primaryKey = PrimaryKey(organizationId)
}

object CalendarChangesDone : Table("calendar_changes_done") {
    val id = text("id")
    val userId = text("user_id")
    val ok = bool("ok")
    val message = text("message").nullable()
    val queued = bool("queued")
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** A circle's change counter: every change of the Calendar takes the next number (phones ask "since"). */
internal object CalendarRevisions {
    /** Must run in a transaction. */
    fun current(organizationId: String): Long =
        CalendarRevs.selectAll().where { CalendarRevs.organizationId eq organizationId }.singleOrNull()?.get(CalendarRevs.rev) ?: 0

    /** The circle's next change number. Must run in a transaction. */
    fun next(organizationId: String): Long {
        val next = current(organizationId) + 1
        if (next == 1L) {
            CalendarRevs.insert { it[CalendarRevs.organizationId] = organizationId; it[rev] = next }
        } else {
            CalendarRevs.update({ CalendarRevs.organizationId eq organizationId }) { it[rev] = next }
        }
        return next
    }
}
