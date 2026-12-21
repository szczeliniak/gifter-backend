package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.invitationMail
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase

class CreateFriendRequestHandler(
  private val requests: FriendRequestUseCase,
  private val limiter: RateLimiter,
) : OperationHandler {
  override val operationId = "createFriendRequest"

  override fun handle(context: RoutingContext): OperationResponse {
    val userId = context.userId()
    val email = context.jsonBody().getString("email")
    limiter.invitationMail(context = context, operationId = operationId, userId = userId, email = email)
    requests.invite(userId = userId, email = email)
    return OperationResponse(201)
  }
}
