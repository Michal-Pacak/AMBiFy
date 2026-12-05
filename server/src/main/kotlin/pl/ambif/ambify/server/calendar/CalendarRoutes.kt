package pl.ambif.ambify.server.calendar

import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import pl.ambif.ambify.server.accounts.session
import pl.ambif.ambify.shared.CalendarPaths
import pl.ambif.ambify.shared.CalendarSyncRequest

fun Route.calendarRoutes(service: CalendarService) {
    authenticate("user") {
        post(CalendarPaths.SYNC) { call.respond(service.sync(call.session(), call.receive<CalendarSyncRequest>())) }
    }
}
