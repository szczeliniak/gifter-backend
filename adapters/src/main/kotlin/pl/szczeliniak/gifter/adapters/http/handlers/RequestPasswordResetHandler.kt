package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.mail
import pl.szczeliniak.gifter.core.port.inbound.PasswordResetUseCase

class RequestPasswordResetHandler(
  private val passwordReset: PasswordResetUseCase,
  private val limiter: RateLimiter,
) : OperationHandler {
  override val operationId = "requestPasswordReset"

  override fun handle(context: RoutingContext): OperationResponse {
    val email = context.jsonBody().getString("email")
    limiter.mail(context = context, operationId = operationId, email = email)
    passwordReset.requestReset(email)
    return OperationResponse(204)
  }
}
