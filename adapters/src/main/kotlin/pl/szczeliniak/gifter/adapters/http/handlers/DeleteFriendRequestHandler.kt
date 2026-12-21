package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase

class DeleteFriendRequestHandler(
  private val requests: FriendRequestUseCase,
) : OperationHandler {
  override val operationId = "deleteFriendRequest"

  override fun handle(context: RoutingContext): OperationResponse {
    requests.remove(userId = context.userId(), requestId = context.pathId("id"))
    return OperationResponse(204)
  }
}
