package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.invitationMail
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase

class ResendFriendRequestHandler(
  private val requests: FriendRequestUseCase,
  private val limiter: RateLimiter,
) : OperationHandler {
  override val operationId = "resendFriendRequest"

  override fun handle(context: RoutingContext): OperationResponse {
    val userId = context.userId()
    requests.resend(userId = userId, requestId = context.pathId("id")) { email ->
      limiter.invitationMail(context = context, operationId = operationId, userId = userId, email = email)
    }
    return OperationResponse(204)
  }
}
