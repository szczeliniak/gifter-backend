package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.PasswordResetUseCase

class ResetPasswordHandler(
  private val passwordReset: PasswordResetUseCase,
) : OperationHandler {
  override val operationId = "resetPassword"

  override fun handle(context: RoutingContext): OperationResponse {
    val body = context.jsonBody()
    passwordReset.reset(token = Secret(body.getString("token")), password = body.getString("password"))
    return OperationResponse(204)
  }
}
