package pl.szczeliniak.gifter

import io.vertx.core.Future
import io.vertx.core.VerticleBase
import io.vertx.ext.web.Router
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.adapters.http.HealthHttpAdapter
import pl.szczeliniak.gifter.adapters.http.HelloWorldHttpAdapter
import pl.szczeliniak.gifter.adapters.http.HttpErrorHandler
import pl.szczeliniak.gifter.core.usecase.GetHelloWorldService

class MainVerticle(
  private val port: Int = httpPort(System.getenv()),
) : VerticleBase() {
  private val logger = LoggerFactory.getLogger(MainVerticle::class.java)

  var actualPort: Int = 0
    private set

  override fun start(): Future<*> {
    val router = Router.router(vertx)
    HttpErrorHandler().register(router)
    HealthHttpAdapter().register(router)
    HelloWorldHttpAdapter(GetHelloWorldService()).register(router)

    return vertx
      .createHttpServer()
      .requestHandler(router)
      .listen(port)
      .onSuccess { server ->
        actualPort = server.actualPort()
        logger.info("HTTP server started on port {}", actualPort)
      }
  }
}
