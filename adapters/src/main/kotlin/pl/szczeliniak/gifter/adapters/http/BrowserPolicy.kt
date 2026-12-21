package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.http.HttpMethod
import io.vertx.ext.web.Router
import io.vertx.ext.web.handler.CorsHandler

private const val HSTS_SECONDS = 365L * 24 * 60 * 60
private const val PREFLIGHT_CACHE_SECONDS = 600
private const val API_PREFIX = "/api/"

private val METHODS = setOf(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS)
private val ALLOWED_HEADERS = setOf("Authorization", "Content-Type", REQUEST_ID_HEADER)
private val EXPOSED_HEADERS = setOf(REQUEST_ID_HEADER, "Retry-After")

internal fun registerSecurityHeaders(
  router: Router,
  hsts: Boolean,
) {
  router.route().handler { context ->
    val response = context.response()
    response.putHeader("X-Content-Type-Options", "nosniff")
    response.putHeader("Referrer-Policy", "no-referrer")
    if (hsts) response.putHeader("Strict-Transport-Security", "max-age=$HSTS_SECONDS")
    if (context
        .request()
        .path()
        .orEmpty()
        .startsWith(API_PREFIX)
    ) {
      response.putHeader("Cache-Control", "no-store")
    }
    context.next()
  }
}

internal fun registerCors(
  router: Router,
  origins: List<String>,
) {
  if (origins.isEmpty()) return
  router.route().handler(
    CorsHandler
      .create()
      .addOrigins(origins)
      .allowedMethods(METHODS)
      .allowedHeaders(ALLOWED_HEADERS)
      .exposedHeaders(EXPOSED_HEADERS)
      .allowCredentials(false)
      .maxAgeSeconds(PREFLIGHT_CACHE_SECONDS),
  )
}
