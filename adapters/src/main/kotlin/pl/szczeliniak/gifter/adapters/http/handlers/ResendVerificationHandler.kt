package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.mail
import pl.szczeliniak.gifter.core.port.inbound.RegistrationUseCase

class ResendVerificationHandler(
  private val registration: RegistrationUseCase,
  private val limiter: RateLimiter,
) : OperationHandler {
  override val operationId = "resendVerification"

  override fun handle(context: RoutingContext): OperationResponse {
    val email = context.jsonBody().getString("email")
    limiter.mail(context = context, operationId = operationId, email = email)
    registration.resendVerification(email)
    return OperationResponse(204)
  }
}
