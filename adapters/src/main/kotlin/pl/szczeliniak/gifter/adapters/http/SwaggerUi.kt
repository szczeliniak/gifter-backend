package pl.szczeliniak.gifter.adapters.http

import io.vertx.ext.web.Router
import io.vertx.ext.web.handler.StaticHandler
import java.util.Properties

// Publishes the OpenAPI specification and the Swagger UI, served from its webjar
class SwaggerUi {
  fun register(router: Router) {
    router.get("/openapi.json").handler { it.response().putHeader("content-type", "application/json").sendFile("openapi.json") }
    router.get("/swagger-ui").handler {
      // The assets are referenced relatively, which requires the trailing slash
      if (it.normalizedPath().endsWith("/")) it.next() else it.redirect("/swagger-ui/")
    }
    // Replaces the initializer of the webjar, which shows an example API
    router.get("/swagger-ui/swagger-initializer.js").handler {
      it.response().putHeader("content-type", "text/javascript").sendFile("swagger-ui/swagger-initializer.js")
    }
    router.get("/swagger-ui/*").handler(StaticHandler.create("META-INF/resources/webjars/swagger-ui/${webjarVersion()}"))
  }

  private fun webjarVersion(): String {
    val path = "/META-INF/maven/org.webjars/swagger-ui/pom.properties"
    val stream = requireNotNull(SwaggerUi::class.java.getResourceAsStream(path)) { "The Swagger UI webjar is missing" }
    return stream.use { Properties().apply { load(it) }.getProperty("version") }
  }
}
