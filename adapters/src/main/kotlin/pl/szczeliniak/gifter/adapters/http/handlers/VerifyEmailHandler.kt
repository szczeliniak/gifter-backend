package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.RegistrationUseCase

class VerifyEmailHandler(
  private val registration: RegistrationUseCase,
) : OperationHandler {
  override val operationId = "verifyEmail"

  override fun handle(context: RoutingContext): OperationResponse {
    registration.verifyEmail(Secret(context.jsonBody().getString("token")))
    return OperationResponse(204)
  }
}
