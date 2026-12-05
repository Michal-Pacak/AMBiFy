package pl.ambif.ambify.server.attention

import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import pl.ambif.ambify.server.accounts.apiLevel
import pl.ambif.ambify.server.accounts.session
import pl.ambif.ambify.shared.ApiLevels
import pl.ambif.ambify.shared.AttentionDecision
import pl.ambif.ambify.shared.AttentionDismiss
import pl.ambif.ambify.shared.AttentionPaths

fun Route.attentionRoutes(service: AttentionService) {
    authenticate("user") {
        get(AttentionPaths.ATTENTION) {
            val level = call.apiLevel()
            call.respond(service.attention(call.session()) { ApiLevels.knows(level, it) })
        }
        post(AttentionPaths.DECIDE) { call.respond(service.decide(call.session(), call.receive<AttentionDecision>())) }
        post(AttentionPaths.DISMISS) {
            service.dismiss(call.session(), call.receive<AttentionDismiss>())
            call.respond(io.ktor.http.HttpStatusCode.NoContent)
        }
    }
}
