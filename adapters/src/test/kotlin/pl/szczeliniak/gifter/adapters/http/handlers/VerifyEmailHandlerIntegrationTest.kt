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
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.core.domain.GoneException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.RegistrationUseCase

@ExtendWith(VertxExtension::class)
class VerifyEmailHandlerIntegrationTest {
  private val registration = mockk<RegistrationUseCase>(relaxUnitFun = true)
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api = TestApi(vertx = vertx, handlers = listOf(VerifyEmailHandler(registration)), authentication = mockk())
  }

  @Test
  fun `verifies an address and reports an expired link`() {
    every { registration.verifyEmail(Secret("old")) } throws GoneException("expired")

    val ok = api.call(operationId = "verifyEmail", path = "/auth/verify-email", json = """{"token":"new"}""")
    val gone = api.call(operationId = "verifyEmail", path = "/auth/verify-email", json = """{"token":"old"}""")

    assertEquals(204, ok.status)
    assertEquals(410, gone.status)
    verify(exactly = 1) { registration.verifyEmail(Secret("new")) }
    verify(exactly = 1) { registration.verifyEmail(Secret("old")) }
  }
}
