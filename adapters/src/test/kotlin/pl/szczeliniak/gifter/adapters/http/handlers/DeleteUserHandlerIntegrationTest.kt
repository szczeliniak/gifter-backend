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
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase

@ExtendWith(VertxExtension::class)
class DeleteUserHandlerIntegrationTest {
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
        handlers = listOf(DeleteUserHandler(profiles = profiles, limiter = limiter)),
        authentication = authentication,
        headers = SIGNED_IN,
      )
  }

  @Test
  fun `deletes an account, counting the attempt, and answers 400 and 403 as the use case does`() {
    every { profiles.deleteAccount(userId = userId, profileId = "$userId", password = Secret("wrong")) } throws
      InvalidInputException(message = "wrong", code = ErrorCode.WRONG_PASSWORD)
    every { profiles.deleteAccount(userId = userId, profileId = "other", password = Secret("password1")) } throws ForbiddenException("no")

    fun delete(
      id: Any,
      password: String,
    ) = api.call(operationId = "deleteUser", path = "/users/$id", json = """{"password":"$password"}""")

    assertEquals(204, delete(id = userId, password = "password1").status)
    val wrong = delete(id = userId, password = "wrong")
    assertEquals(400, wrong.status)
    assertEquals(JsonObject().put("error", "Bad Request").put("code", "WRONG_PASSWORD"), JsonObject(wrong.body))
    assertEquals(403, delete(id = "other", password = "password1").status)

    verify(exactly = 3) { limiter.acquire(limit = AccountLimits.passwordChange, key = "$userId") }
    verify(exactly = 1) { profiles.deleteAccount(userId = userId, profileId = "$userId", password = Secret("password1")) }
    verify(exactly = 1) { profiles.deleteAccount(userId = userId, profileId = "$userId", password = Secret("wrong")) }
    verify(exactly = 1) { profiles.deleteAccount(userId = userId, profileId = "other", password = Secret("password1")) }
    verify(exactly = 3) { authentication.authenticate(Secret("token-1")) }
  }

  @Test
  fun `refuses a password longer than 256 characters`() {
    val result = api.call(operationId = "deleteUser", path = "/users/$userId", json = """{"password":"${"a".repeat(257)}"}""")

    assertEquals(400, result.status)
    assertEquals(JsonObject().put("error", "Bad Request"), JsonObject(result.body))
    verify(exactly = 0) { profiles.deleteAccount(userId = any(), profileId = any(), password = any()) }
    verify(exactly = 0) { limiter.acquire(limit = any(), key = any()) }
  }
}
