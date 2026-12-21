package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.bearerToken
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase

class LogoutHandler(
  private val authentication: AuthenticationUseCase,
) : OperationHandler {
  override val operationId = "logout"

  override fun handle(context: RoutingContext): OperationResponse {
    authentication.logout(bearerToken(context))
    return OperationResponse(204)
  }
}
