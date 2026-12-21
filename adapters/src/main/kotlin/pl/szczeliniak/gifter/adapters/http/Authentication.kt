package pl.szczeliniak.gifter.adapters.http

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.UnauthorizedException
import java.util.UUID

private const val USER_ID = "userId"
private const val SCHEME = "Bearer "

internal fun bearerToken(context: RoutingContext): Secret {
  val header = context.request().getHeader("Authorization").orEmpty()
  val token = header.substring(minOf(a = SCHEME.length, b = header.length)).trim()
  if (!header.startsWith(prefix = SCHEME, ignoreCase = true) || token.isEmpty()) {
    throw UnauthorizedException("No login token")
  }
  return Secret(token)
}

internal fun RoutingContext.signIn(userId: UUID) {
  put(USER_ID, userId)
}

internal fun RoutingContext.userId(): UUID = requireNotNull(get<UUID>(USER_ID)) { "The operation does not require a login" }
