package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.core.port.inbound.GetHelloWorldUseCase

class HelloWorldHttpAdapter(
  private val getHelloWorld: GetHelloWorldUseCase,
) {
  fun register(router: Router) {
    router.get("/hello/world").handler(::handle)
  }

  private fun handle(context: RoutingContext) {
    val greeting = getHelloWorld.getHelloWorld()
    context.json(JsonObject().put("message", greeting.message))
  }
}
