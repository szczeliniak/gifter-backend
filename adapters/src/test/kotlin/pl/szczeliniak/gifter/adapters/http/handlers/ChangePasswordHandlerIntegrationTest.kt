package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.AccountLimits
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN_USER_ID
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.adapters.http.signedInAuthentication
import pl.szczeliniak.gifter.core.domain.ErrorCode
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase

@ExtendWith(VertxExtension::class)
class ChangePasswordHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val profiles = mockk<ProfileUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val limiter = mockk<RateLimiter>(relaxUnitFun = true)
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(ChangePasswordHandler(profiles = profiles, limiter = limiter)),
        authentication = authentication,
        headers = SIGNED_IN,
      )
  }

  @Test
  fun `changes a password`() {
    val result =
      api.call(
        operationId = "changePassword",
        path = "/users/$userId/password",
        json = """{"currentPassword":"password1","newPassword":"password2"}""",
      )

    assertEquals(204, result.status)
    verify(exactly = 1) { limiter.acquire(limit = AccountLimits.passwordChange, key = "$userId") }
    verify(exactly = 1) {
      profiles.changePassword(
        userId = userId,
        profileId = "$userId",
        currentPassword = Secret("password1"),
        newPassword = "password2",
      )
    }
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
  }

  @Test
  fun `answers 400 with the code of a wrong current password`() {
    every {
      profiles.changePassword(userId = userId, profileId = "$userId", currentPassword = Secret("wrong"), newPassword = "password2")
    } throws InvalidInputException(message = "Wrong current password", code = ErrorCode.WRONG_PASSWORD)

    val result =
      api.call(
        operationId = "changePassword",
        path = "/users/$userId/password",
        json = """{"currentPassword":"wrong","newPassword":"password2"}""",
      )

    assertEquals(400, result.status)
    assertEquals(JsonObject().put("error", "Bad Request").put("code", "WRONG_PASSWORD"), JsonObject(result.body))
    verify(exactly = 1) {
      profiles.changePassword(userId = userId, profileId = "$userId", currentPassword = Secret("wrong"), newPassword = "password2")
    }
  }

  @Test
  fun `refuses a current or a new password longer than 256 characters`() {
    val long = "a".repeat(257)
    listOf("""{"currentPassword":"$long","newPassword":"password2"}""", """{"currentPassword":"password1","newPassword":"$long"}""")
      .forEach {
        val result = api.call(operationId = "changePassword", path = "/users/$userId/password", json = it)

        assertEquals(400, result.status, it.take(40))
        assertEquals(JsonObject().put("error", "Bad Request"), JsonObject(result.body), it.take(40))
      }

    verify(exactly = 0) { profiles.changePassword(userId = any(), profileId = any(), currentPassword = any(), newPassword = any()) }
    verify(exactly = 0) { limiter.acquire(limit = any(), key = any()) }
  }
}
