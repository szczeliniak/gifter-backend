package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.login
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase

class LoginHandler(
  private val authentication: AuthenticationUseCase,
  private val limiter: RateLimiter,
) : OperationHandler {
  override val operationId = "login"

  override fun handle(context: RoutingContext): OperationResponse {
    val body = context.jsonBody()
    limiter.login(context = context, email = body.getString("email"))
    val login = authentication.login(email = body.getString("email"), password = Secret(body.getString("password")))
    val user =
      JsonObject()
        .put("id", login.user.id.toString())
        .put("name", login.user.name)
        .put("color", login.user.color.name)
    return OperationResponse(status = 200, body = JsonObject().put("token", login.token.value).put("user", user))
  }
}
