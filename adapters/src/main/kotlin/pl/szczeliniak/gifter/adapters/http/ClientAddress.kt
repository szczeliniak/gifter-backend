package pl.szczeliniak.gifter.adapters.http

import io.vertx.ext.web.Router
import io.vertx.ext.web.RoutingContext

private const val CLIENT = "client"
private const val FORWARDED_FOR = "X-Forwarded-For"
private val ADDRESS = Regex("[0-9A-Fa-f:.]{2,45}")

internal fun clientAddress(
  peer: String,
  forwardedFor: List<String>,
  trustedProxyHops: Int,
): String {
  if (trustedProxyHops == 0) return peer
  val chain = forwardedFor.flatMap { it.split(',') }.map { it.trim() }
  val client = chain.getOrNull(chain.size - trustedProxyHops)
  return client?.takeIf { ADDRESS.matches(it) }?.lowercase() ?: peer
}

internal fun RoutingContext.client(): String = get(CLIENT) ?: request().remoteAddress()?.host().orEmpty()

internal fun registerClientAddress(
  router: Router,
  trustedProxyHops: Int,
) {
  router.route().handler { context ->
    context.put(
      CLIENT,
      clientAddress(
        peer =
          context
            .request()
            .remoteAddress()
            ?.host()
            .orEmpty(),
        forwardedFor = context.request().headers().getAll(FORWARDED_FOR),
        trustedProxyHops = trustedProxyHops,
      ),
    )
    context.next()
  }
}
