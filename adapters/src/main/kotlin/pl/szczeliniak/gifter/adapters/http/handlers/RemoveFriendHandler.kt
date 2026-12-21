package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.FriendUseCase

class RemoveFriendHandler(
  private val friends: FriendUseCase,
) : OperationHandler {
  override val operationId = "removeFriend"

  override fun handle(context: RoutingContext): OperationResponse {
    friends.remove(userId = context.userId(), friendId = context.pathId("userId"))
    return OperationResponse(204)
  }
}
