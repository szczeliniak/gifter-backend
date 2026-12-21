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
import pl.szczeliniak.gifter.core.port.inbound.PasswordResetUseCase

@ExtendWith(VertxExtension::class)
class ResetPasswordHandlerIntegrationTest {
  private val passwordReset = mockk<PasswordResetUseCase>(relaxUnitFun = true)
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api = TestApi(vertx = vertx, handlers = listOf(ResetPasswordHandler(passwordReset)), authentication = mockk())
  }

  @Test
  fun `sets a new password, and reports an expired link`() {
    every { passwordReset.reset(token = Secret("old"), password = any()) } throws GoneException("expired")

    fun reset(token: String) =
      api.call(operationId = "resetPassword", path = "/auth/reset-password", json = """{"token":"$token","password":"password2"}""")

    assertEquals(204, reset("new").status)
    assertEquals(410, reset("old").status)
    verify(exactly = 1) { passwordReset.reset(token = Secret("new"), password = "password2") }
    verify(exactly = 1) { passwordReset.reset(token = Secret("old"), password = "password2") }
  }

  @Test
  fun `refuses a new password longer than 256 characters`() {
    val result =
      api.call(
        operationId = "resetPassword",
        path = "/auth/reset-password",
        json = """{"token":"new","password":"${"a".repeat(257)}"}""",
      )

    assertEquals(400, result.status)
    verify(exactly = 0) { passwordReset.reset(token = any(), password = any()) }
  }
}
