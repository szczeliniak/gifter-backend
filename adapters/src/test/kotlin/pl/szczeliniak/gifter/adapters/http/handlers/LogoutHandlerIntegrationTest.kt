package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN_USER_ID
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase

@ExtendWith(VertxExtension::class)
class LogoutHandlerIntegrationTest {
  private val authentication =
    mockk<AuthenticationUseCase>(relaxUnitFun = true) { every { authenticate(Secret("token-1")) } returns SIGNED_IN_USER_ID }
  private lateinit var vertx: Vertx

  @BeforeEach
  fun start(vertx: Vertx) {
    this.vertx = vertx
  }

  private fun api(headers: Map<String, String>) =
    TestApi(
      vertx = vertx,
      handlers = listOf(LogoutHandler(authentication = authentication)),
      authentication = authentication,
      headers = headers,
    )

  @Test
  fun `signs out the token of the request`() {
    val result = api(SIGNED_IN).call(operationId = "logout", path = "/auth/logout")

    assertEquals(204, result.status)
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { authentication.logout(Secret("token-1")) }
  }

  @Test
  fun `refuses a request without a login`() {
    val result = api(emptyMap()).call(operationId = "logout", path = "/auth/logout")

    assertEquals(401, result.status)
    verify(exactly = 0) { authentication.logout(any()) }
  }
}
