package pl.ambif.ambify.server.calendar.google

import io.ktor.http.ContentType
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import pl.ambif.ambify.server.accounts.session
import pl.ambif.ambify.shared.GoogleConnectRequest
import pl.ambif.ambify.shared.GooglePaths
import pl.ambif.ambify.shared.GoogleStartRequest

fun Route.googleRoutes(service: GoogleCalendarService) {
    // Google's return in the browser: no AMBiFy sign-in there, the state ties it to the attempt.
    get(GooglePaths.CALLBACK) {
        val page = service.callback(call.parameters["state"], call.parameters["code"], call.parameters["error"])
        call.respondText(page, ContentType.Text.Html.withParameter("charset", "utf-8"))
    }
    authenticate("user") {
        get(GooglePaths.STATE) { call.respond(service.state(call.session())) }
        delete(GooglePaths.STATE) { call.respond(service.disconnect(call.session())) }
        post(GooglePaths.START) { call.respond(service.start(call.session(), call.receive<GoogleStartRequest>())) }
        post(GooglePaths.SYNC_NOW) { call.respond(service.syncNow(call.session())) }
        get(GooglePaths.calendars("{id}")) { call.respond(service.calendars(call.session(), call.parameters["id"]!!)) }
        post(GooglePaths.connect("{id}")) {
            call.respond(service.connect(call.session(), call.parameters["id"]!!, call.receive<GoogleConnectRequest>()))
        }
    }
}
