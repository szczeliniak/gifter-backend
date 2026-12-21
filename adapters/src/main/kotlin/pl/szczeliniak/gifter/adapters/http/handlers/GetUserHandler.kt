package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.person
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.domain.toPerson
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase

class GetUserHandler(
  private val profiles: ProfileUseCase,
) : OperationHandler {
  override val operationId = "getUser"

  override fun handle(context: RoutingContext): OperationResponse {
    val user = profiles.profile(userId = context.userId(), profileId = context.pathId("id"))
    return OperationResponse(status = 200, body = person(user.toPerson()))
  }
}
