package pl.ambif.ambify.server.calendar.google

import org.jetbrains.exposed.v1.core.Table

// Mirrors of the tables created by V027__google_calendar.sql (the SQL file is the source of truth).

object GoogleAuths : Table("google_auths") {
    val id = text("id")
    val organizationId = text("organization_id")
    val userId = text("user_id")
    val state = text("state")
    val email = text("email").nullable()
    val token = text("token").nullable()
    val result = text("result").nullable()
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object GoogleConnections : Table("google_connections") {
    val organizationId = text("organization_id")
    val email = text("email")
    val token = text("token")
    val calendarId = text("calendar_id")
    val calendarName = text("calendar_name")
    val connectedBy = text("connected_by")
    val connectedAt = long("connected_at")
    val syncToken = text("sync_token").nullable()
    val pushedRev = long("pushed_rev")
    val lastSyncAt = long("last_sync_at").nullable()
    val problem = text("problem").nullable()
    override val primaryKey = PrimaryKey(organizationId)
}

object GoogleEventLinks : Table("google_event_links") {
    val organizationId = text("organization_id")
    val eventId = text("event_id")
    val googleId = text("google_id")
    val activity = bool("activity")
    val syncedRev = long("synced_rev")
    val etag = text("etag").nullable()
    val activityHash = text("activity_hash").nullable()
    override val primaryKey = PrimaryKey(organizationId, eventId)
}

object GoogleSyncLog : Table("google_sync_log") {
    val id = long("id").autoIncrement()
    val organizationId = text("organization_id")
    val at = long("at")
    val direction = text("direction")
    val eventId = text("event_id").nullable()
    val what = text("what")
    val lost = text("lost").nullable()
    override val primaryKey = PrimaryKey(id)
}
