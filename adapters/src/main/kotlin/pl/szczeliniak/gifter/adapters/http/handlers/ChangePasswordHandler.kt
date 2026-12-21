package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.passwordChange
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase

class ChangePasswordHandler(
  private val profiles: ProfileUseCase,
  private val limiter: RateLimiter,
) : OperationHandler {
  override val operationId = "changePassword"

  override fun handle(context: RoutingContext): OperationResponse {
    val body = context.jsonBody()
    limiter.passwordChange(context.userId())
    profiles.changePassword(
      userId = context.userId(),
      profileId = context.pathId("id"),
      currentPassword = Secret(body.getString("currentPassword")),
      newPassword = body.getString("newPassword"),
    )
    return OperationResponse(204)
  }
}
