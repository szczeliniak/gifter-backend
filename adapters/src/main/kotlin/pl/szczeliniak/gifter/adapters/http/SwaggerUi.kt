package pl.szczeliniak.gifter.adapters.http

import io.vertx.ext.web.Router
import io.vertx.ext.web.handler.StaticHandler
import java.util.Properties

internal class SwaggerUi {
  fun register(router: Router) {
    router.get("/openapi.yaml").handler { it.response().putHeader("content-type", "application/yaml").sendFile("openapi.yaml") }
    router.get("/swagger-ui").handler {
      if (it.normalizedPath().endsWith("/")) it.next() else it.redirect("/swagger-ui/")
    }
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
