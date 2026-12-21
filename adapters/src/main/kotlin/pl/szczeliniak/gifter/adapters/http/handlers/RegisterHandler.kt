package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.mail
import pl.szczeliniak.gifter.core.port.inbound.RegistrationUseCase

class RegisterHandler(
  private val registration: RegistrationUseCase,
  private val limiter: RateLimiter,
) : OperationHandler {
  override val operationId = "register"

  override fun handle(context: RoutingContext): OperationResponse {
    val body = context.jsonBody()
    val email = body.getString("email")
    limiter.mail(context = context, operationId = operationId, email = email)
    registration.register(
      name = body.getString("name"),
      email = email,
      password = body.getString("password"),
    )
    return OperationResponse(201)
  }
}
