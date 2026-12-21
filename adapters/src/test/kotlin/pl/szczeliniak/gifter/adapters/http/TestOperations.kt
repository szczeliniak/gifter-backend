package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.openapi.contract.OpenAPIContract
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import java.time.Clock
import java.util.concurrent.Executor
import java.util.concurrent.Executors

fun operationHandler(id: String): OperationHandler {
  val handler = mockk<OperationHandler>()
  every { handler.operationId } returns id
  every { handler.handle(any()) } returns OperationResponse(status = 200, body = JsonObject().put("handledBy", id))
  return handler
}

fun startRouter(
  vertx: Vertx,
  handlers: List<OperationHandler>,
  settings: HttpSettings = HttpSettings(),
): Int {
  val api =
    OpenApiRouter(
      handlers = handlers,
      executor = Executors.newVirtualThreadPerTaskExecutor(),
      authentication = mockk(),
      rateLimiter = InMemoryRateLimiter(Clock.systemUTC()),
      specification = "openapi-router-test.yaml",
    )
  val health = HealthHandler(healthCheck = { true }, executor = Executors.newVirtualThreadPerTaskExecutor())
  val router = HttpRouter(apiRouter = api, health = health, settings = settings).create(vertx).awaitResult()
  return vertx
    .createHttpServer()
    .requestHandler(router)
    .listen(0, TEST_HOST)
    .awaitResult()
    .actualPort()
}

fun startApplicationApi(
  vertx: Vertx,
  handlers: List<OperationHandler>,
  authentication: AuthenticationUseCase,
  executor: Executor = Executor(Runnable::run),
): Int {
  val handled = handlers.map { it.operationId }
  val others =
    OpenAPIContract
      .from(vertx, "openapi.yaml")
      .awaitResult()
      .operations()
      .map { it.operationId }
      .filterNot { it in handled }
  val api =
    OpenApiRouter(
      handlers = handlers + others.map(::operationHandler),
      executor = executor,
      authentication = authentication,
      rateLimiter = InMemoryRateLimiter(Clock.systemUTC()),
    )
  val health = HealthHandler(healthCheck = { true }, executor = Runnable::run)
  val router = HttpRouter(apiRouter = api, health = health).create(vertx).awaitResult()
  return vertx
    .createHttpServer()
    .requestHandler(router)
    .listen(0, TEST_HOST)
    .awaitResult()
    .actualPort()
}
