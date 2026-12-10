package pl.ambif.ambify.server.accounts

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.ambif.ambify.shared.GroupWordChoice
import pl.ambif.ambify.shared.PhotoHidden
import pl.ambif.ambify.shared.PhotoRules
import pl.ambif.ambify.shared.PhotosSetting
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import pl.ambif.ambify.shared.AccountPaths
import pl.ambif.ambify.shared.Dashboard
import pl.ambif.ambify.shared.DashboardPaths
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.ApiError
import pl.ambif.ambify.shared.ApiHeaders
import pl.ambif.ambify.shared.ApiLevels
import pl.ambif.ambify.shared.CommunityModules
import pl.ambif.ambify.shared.PermissionTable
import pl.ambif.ambify.shared.AuthPaths
import pl.ambif.ambify.shared.ChangePasswordRequest
import pl.ambif.ambify.shared.CreateCommunityRequest
import pl.ambif.ambify.shared.DeleteCommunityRequest
import pl.ambif.ambify.shared.OwnerTransferAnswer
import pl.ambif.ambify.shared.OwnerTransferRequest
import pl.ambif.ambify.shared.EmailRequest
import pl.ambif.ambify.shared.GrantRequest
import pl.ambif.ambify.shared.JoinRequest
import pl.ambif.ambify.shared.LoginRequest
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.shared.ModuleOrder
import pl.ambif.ambify.shared.ModulePaths
import pl.ambif.ambify.shared.ModuleSwitch
import pl.ambif.ambify.shared.PermissionChange
import pl.ambif.ambify.shared.PermissionPaths
import pl.ambif.ambify.shared.PlatformPaths
import pl.ambif.ambify.shared.ProfileUpdate
import pl.ambif.ambify.shared.RefreshRequest
import pl.ambif.ambify.shared.RegisterRequest
import pl.ambif.ambify.shared.ResetPasswordRequest
import pl.ambif.ambify.shared.RoleCreate
import pl.ambif.ambify.shared.RoleMove
import pl.ambif.ambify.shared.RoleRename
import pl.ambif.ambify.shared.RoleRequest
import pl.ambif.ambify.shared.SetupRequest

internal const val AUTH = "user"

fun Application.installAccountAuth(service: AccountService, tokens: AccessTokens) {
    install(Authentication) {
        jwt(AUTH) {
            verifier(tokens.verifier)
            validate { credential ->
                val userId = credential.payload.subject
                val sessionId = credential.payload.getClaim(AccessTokens.SESSION_CLAIM).asString()
                if (userId != null && sessionId != null && service.sessionActive(userId, sessionId)) {
                    UserSession(userId, sessionId)
                } else {
                    null
                }
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, ApiError("unauthorized", "Zaloguj się ponownie."))
            }
        }
    }
}

fun Route.accountRoutes(service: AccountService, photos: ProfilePhotos) {
    get(AuthPaths.STATUS) { call.respond(service.status()) }
    post(AuthPaths.SETUP) { call.respond(service.setup(call.receive<SetupRequest>())) }
    post(AuthPaths.REGISTER) { call.respond(service.register(call.receive<RegisterRequest>())) }
    post(AuthPaths.LOGIN) { call.respond(service.login(call.receive<LoginRequest>())) }
    post(AuthPaths.REFRESH) { call.respond(service.refresh(call.receive<RefreshRequest>().refreshToken)) }
    post(AuthPaths.RESET_PASSWORD) {
        service.resetPassword(call.receive<ResetPasswordRequest>())
        call.respond(HttpStatusCode.NoContent)
    }

    authenticate(AUTH) {
        post(AuthPaths.LOGOUT) {
            service.logout(call.session())
            call.respond(HttpStatusCode.NoContent)
        }
        // Before 0.8.0 the apps crash on the Calendar's new actions in "permissions" (found testing 0.7.12 → 0.8.0).
        get(AccountPaths.ME) { call.respond(service.me(call.session()).forLevel(call.apiLevel())) }
        put(AccountPaths.ME) { call.respond(service.updateProfile(call.session(), call.receive<ProfileUpdate>()).forLevel(call.apiLevel())) }
        post(AccountPaths.PASSWORD) {
            service.changePassword(call.session(), call.receive<ChangePasswordRequest>())
            call.respond(HttpStatusCode.NoContent)
        }
        put(AccountPaths.GROUP_WORD) { call.respond(service.setGroupWord(call.session(), call.receive<GroupWordChoice>()).forLevel(call.apiLevel())) }
        get(AccountPaths.SESSIONS) { call.respond(service.devices(call.session())) }
        delete("${AccountPaths.SESSIONS}/{id}") {
            service.signOutDevice(call.session(), call.parameters["id"]!!)
            call.respond(HttpStatusCode.NoContent)
        }
        get(DashboardPaths.DASHBOARD) { call.respond(service.dashboard(call.session())) }
        put(DashboardPaths.DASHBOARD) {
            service.saveDashboard(call.session(), call.receive<Dashboard>())
            call.respond(HttpStatusCode.NoContent)
        }
        get(AccountPaths.MODULE_ORDER) { call.respond(ModuleOrder(service.moduleOrder(call.session()))) }
        put(AccountPaths.MODULE_ORDER) {
            service.saveModuleOrder(call.session(), call.receive<ModuleOrder>().routes)
            call.respond(HttpStatusCode.NoContent)
        }

        put(AccountPaths.MY_PHOTO) {
            val session = call.session()
            val upload = photos.incoming()
            val size = withContext(Dispatchers.IO) {
                call.receiveChannel().toInputStream().use { input ->
                    upload.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (total <= PhotoRules.MAX_BYTES) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            total += read
                        }
                        total
                    }
                }
            }
            if (size > PhotoRules.MAX_BYTES) {
                upload.delete()
                throw ApiException(HttpStatusCode.PayloadTooLarge, "photo_too_big", "Zdjęcie jest za duże (najwyżej 5 MB).")
            }
            withContext(Dispatchers.IO) { photos.set(session, upload) }
            call.respond(service.me(session).forLevel(call.apiLevel()))
        }
        put(AccountPaths.FAMILY_AVATAR) {
            val session = call.session()
            val upload = photos.incoming()
            val size = withContext(Dispatchers.IO) {
                call.receiveChannel().toInputStream().use { input ->
                    upload.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (total <= PhotoRules.MAX_BYTES) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            total += read
                        }
                        total
                    }
                }
            }
            if (size > PhotoRules.MAX_BYTES) {
                upload.delete()
                throw ApiException(HttpStatusCode.PayloadTooLarge, "photo_too_big", "Zdjęcie jest za duże (najwyżej 5 MB).")
            }
            withContext(Dispatchers.IO) { photos.setCircle(session, upload) }
            call.respond(service.me(session).forLevel(call.apiLevel()))
        }
        delete(AccountPaths.FAMILY_AVATAR) {
            photos.deleteCircle(call.session())
            call.respond(service.me(call.session()).forLevel(call.apiLevel()))
        }
        put(AccountPaths.FAMILY_AVATAR_COLOR) {
            photos.setCircleColor(call.session(), call.receive<pl.ambif.ambify.shared.CircleColor>().color)
            call.respond(service.me(call.session()).forLevel(call.apiLevel()))
        }
        get("${AccountPaths.CIRCLES}/{circleId}/photo/{photoId}") {
            val file = photos.circleFile(
                call.session(), call.parameters["circleId"]!!, call.parameters["photoId"]!!,
                small = call.request.queryParameters["size"] == "s",
            )
            call.response.header(HttpHeaders.CacheControl, "private, max-age=31536000, immutable")
            call.respond(LocalFileContent(file, ContentType.Image.JPEG))
        }
        delete(AccountPaths.MY_PHOTO) {
            photos.delete(call.session())
            call.respond(service.me(call.session()).forLevel(call.apiLevel()))
        }
        get("${AccountPaths.PEOPLE}/{userId}/photo/{photoId}") {
            val file = photos.file(
                call.session(), call.parameters["userId"]!!, call.parameters["photoId"]!!,
                small = call.request.queryParameters["size"] == "s",
            )
            // A new photo gets a new id, so the old address never changes its picture.
            call.response.header(HttpHeaders.CacheControl, "private, max-age=31536000, immutable")
            call.respond(LocalFileContent(file, ContentType.Image.JPEG))
        }
        put(AccountPaths.FAMILY_PHOTOS) {
            photos.setBlocked(call.session(), call.receive<PhotosSetting>().blocked)
            call.respond(HttpStatusCode.NoContent)
        }
        put("${AccountPaths.MEMBERS}/{id}/${AccountPaths.PHOTO_HIDDEN}") {
            photos.setHidden(call.session(), call.parameters["id"]!!, call.receive<PhotoHidden>().hidden)
            call.respond(HttpStatusCode.NoContent)
        }

        get(AccountPaths.FAMILY) { call.respond(service.family(call.session())) }
        put(AccountPaths.FAMILY) {
            service.renameCommunity(call.session(), call.receive<CreateCommunityRequest>().name)
            call.respond(HttpStatusCode.NoContent)
        }
        post(AccountPaths.OWNER_TRANSFER) {
            service.requestOwnerTransfer(call.session(), call.receive<OwnerTransferRequest>())
            call.respond(HttpStatusCode.NoContent)
        }
        delete(AccountPaths.OWNER_TRANSFER) {
            service.cancelOwnerTransfer(call.session())
            call.respond(HttpStatusCode.NoContent)
        }
        post(AccountPaths.OWNER_TRANSFER_ANSWER) {
            service.answerOwnerTransfer(call.session(), call.receive<OwnerTransferAnswer>())
            call.respond(HttpStatusCode.NoContent)
        }
        delete(AccountPaths.COMMUNITY) {
            service.deleteCommunity(call.session(), DeleteCommunityRequest(call.request.queryParameters["name"].orEmpty()))
            call.respond(HttpStatusCode.NoContent)
        }
        post(AccountPaths.LEAVE) {
            service.leave(call.session())
            call.respond(HttpStatusCode.NoContent)
        }
        post(AccountPaths.INVITATIONS) { call.respond(service.createInvitation(call.session())) }
        delete("${AccountPaths.INVITATIONS}/{code}") {
            service.cancelInvitation(call.session(), call.parameters["code"]!!)
            call.respond(HttpStatusCode.NoContent)
        }
        delete("${AccountPaths.MEMBERS}/{id}") {
            service.removeMember(call.session(), call.parameters["id"]!!)
            call.respond(HttpStatusCode.NoContent)
        }
        post("${AccountPaths.MEMBERS}/{id}/password-reset") {
            call.respond(service.createResetCode(call.session(), call.parameters["id"]!!))
        }
        put("${AccountPaths.MEMBERS}/{id}/role") {
            service.setRole(call.session(), call.parameters["id"]!!, call.receive<RoleRequest>().roleId)
            call.respond(HttpStatusCode.NoContent)
        }
        post("${AccountPaths.MEMBERS}/{id}/sign-out") {
            service.signOutMember(call.session(), call.parameters["id"]!!)
            call.respond(HttpStatusCode.NoContent)
        }

        get(AccountPaths.COMMUNITIES) { call.respond(service.communities(call.session().userId)) }
        post(AccountPaths.COMMUNITIES) {
            call.respond(call.receive<CreateCommunityRequest>().let { service.createCommunity(call.session(), it.name, it.groupWord) })
        }
        post(AccountPaths.JOIN) { call.respond(service.join(call.session(), call.receive<JoinRequest>().code)) }

        get(PermissionPaths.ROLES) { call.respond(service.permissionTable(call.session()).roles) }
        post(PermissionPaths.ROLES) { call.respond(service.createRole(call.session(), call.receive<RoleCreate>())) }
        put("${PermissionPaths.ROLES}/{id}") {
            call.respond(service.renameRole(call.session(), call.parameters["id"]!!, call.receive<RoleRename>().name))
        }
        post("${PermissionPaths.ROLES}/{id}/move") {
            call.respond(service.moveRole(call.session(), call.parameters["id"]!!, call.receive<RoleMove>().up))
        }
        delete("${PermissionPaths.ROLES}/{id}") { call.respond(service.deleteRole(call.session(), call.parameters["id"]!!)) }
        get(PermissionPaths.PERMISSIONS) { call.respond(service.permissionTable(call.session()).forLevel(call.apiLevel())) }
        put("${PermissionPaths.PERMISSIONS}/{roleId}/{action}") {
            val action = Action.entries.firstOrNull { it.name == call.parameters["action"] } ?: throw notFound()
            call.respond(service.setPermission(call.session(), call.parameters["roleId"]!!, action, call.receive<PermissionChange>().mode).forLevel(call.apiLevel()))
        }
        get(PermissionPaths.REQUESTS) { call.respond(service.requests(call.session()).filter { ApiLevels.knows(call.apiLevel(), it.action) }) }
        post("${PermissionPaths.REQUESTS}/{id}/approve") {
            service.decide(call.session(), call.parameters["id"]!!, approve = true)
            call.respond(HttpStatusCode.NoContent)
        }
        post("${PermissionPaths.REQUESTS}/{id}/reject") {
            service.decide(call.session(), call.parameters["id"]!!, approve = false)
            call.respond(HttpStatusCode.NoContent)
        }

        get(ModulePaths.MODULES) { call.respond(service.modules(call.session()).forLevel(call.apiLevel())) }
        put("${ModulePaths.MODULES}/{module}") {
            val module = ModuleId.entries.firstOrNull { it.name == call.parameters["module"] } ?: throw notFound()
            call.respond(service.setModule(call.session(), module, call.receive<ModuleSwitch>().enabled).forLevel(call.apiLevel()))
        }

        get(PlatformPaths.COMMUNITIES) { call.respond(service.platformCommunities(call.session())) }
        get(PlatformPaths.ACCOUNTS) { call.respond(service.platformAccounts(call.session())) }
        put("${PlatformPaths.COMMUNITIES}/{id}/grants/{key}") {
            val granted = call.receive<GrantRequest>().granted
            service.setGrant(call.session(), call.parameters["id"]!!, call.parameters["key"]!!, granted)
            call.respond(HttpStatusCode.NoContent)
        }
        post(PlatformPaths.FOUNDING_CREDITS) {
            service.addFoundingCredit(call.session(), call.receive<EmailRequest>().email)
            call.respond(HttpStatusCode.NoContent)
        }
        post(PlatformPaths.FOUNDING_CREDITS_REVOKE) {
            service.removeFoundingCredit(call.session(), call.receive<EmailRequest>().email)
            call.respond(HttpStatusCode.NoContent)
        }
        post(PlatformPaths.RESET_CODES) {
            call.respond(service.platformResetCode(call.session(), call.receive<EmailRequest>().email))
        }
    }
}

internal fun ApplicationCall.session(): UserSession =
    principal<UserSession>()!!.copy(communityId = request.headers[ApiHeaders.COMMUNITY]?.ifBlank { null })

internal fun notFound() = ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")

/** What the app knows ([ApiHeaders.API_LEVEL]); apps before 0.8.0 do not send it. */
internal fun ApplicationCall.apiLevel(): Int = request.headers[ApiHeaders.API_LEVEL]?.toIntOrNull() ?: 1

internal fun pl.ambif.ambify.shared.Me.forLevel(level: Int) = copy(permissions = permissions.filterKeys { ApiLevels.knows(level, it) })

internal fun PermissionTable.forLevel(level: Int) = copy(cells = cells.filter { ApiLevels.knows(level, it.action) })

internal fun CommunityModules.forLevel(level: Int) = copy(
    features = features.filter { ApiLevels.knows(level, it) },
    ownedFeatures = ownedFeatures.filter { ApiLevels.knows(level, it) },
)
