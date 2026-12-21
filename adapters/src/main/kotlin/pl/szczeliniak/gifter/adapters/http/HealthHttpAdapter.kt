package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router

// Reports only that the server handles requests; no external dependencies are checked
class HealthHttpAdapter {
  fun register(router: Router) {
    router.get("/health").handler { it.json(JsonObject().put("status", "UP")) }
  }
}
