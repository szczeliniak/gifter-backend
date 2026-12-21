package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.vertx.core.Vertx
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import java.util.UUID
import java.util.concurrent.Executor

val SIGNED_IN_USER_ID: UUID = UUID.fromString("6f9619ff-8b86-4d01-b42d-00c04fc964ff")

val SIGNED_IN = mapOf("Authorization" to "Bearer token-1")

fun signedInAuthentication(): AuthenticationUseCase = mockk { every { authenticate(Secret("token-1")) } returns SIGNED_IN_USER_ID }

class TestApi(
  vertx: Vertx,
  handlers: List<OperationHandler>,
  authentication: AuthenticationUseCase,
  private val headers: Map<String, String> = emptyMap(),
  executor: Executor = Executor(Runnable::run),
) {
  private val contract = ContractCheck(vertx)
  val port = startApplicationApi(vertx = vertx, handlers = handlers, authentication = authentication, executor = executor)

  fun call(
    operationId: String,
    path: String,
    json: String? = null,
  ): HttpResult = contract.call(port = port, operationId = operationId, path = path, json = json, headers = headers)
}
