package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.ext.web.Router

class HttpRouter(
  private val apiRouter: OpenApiRouter,
  private val health: HealthHandler,
  private val settings: HttpSettings = HttpSettings(),
) {
  fun create(vertx: Vertx): Future<Router> =
    apiRouter.create(vertx).map { api ->
      val router = Router.router(vertx)
      RequestLoggingHandler().register(router)
      registerClientAddress(router = router, trustedProxyHops = settings.trustedProxyHops)
      registerSecurityHeaders(router = router, hsts = settings.hsts)
      registerCors(router = router, origins = settings.corsOrigins)
      health.register(router)
      if (settings.swaggerEnabled) SwaggerUi().register(router)
      router.route("/api/*").subRouter(api)
      HttpErrorHandler().register(router)
      router
    }
}
