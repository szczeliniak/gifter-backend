package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase

class UpdateUserHandler(
  private val profiles: ProfileUseCase,
) : OperationHandler {
  override val operationId = "updateUser"

  override fun handle(context: RoutingContext): OperationResponse {
    val body = context.jsonBody()
    profiles.update(
      userId = context.userId(),
      profileId = context.pathId("id"),
      name = body.getString("name"),
      color = Color.valueOf(body.getString("color")),
      bio = body.getString("bio"),
    )
    return OperationResponse(204)
  }
}
