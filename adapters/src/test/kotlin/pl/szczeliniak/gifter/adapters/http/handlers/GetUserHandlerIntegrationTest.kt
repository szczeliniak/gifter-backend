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
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN_USER_ID
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.adapters.http.signedInAuthentication
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase
import java.time.Instant

@ExtendWith(VertxExtension::class)
class GetUserHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val profiles = mockk<ProfileUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api = TestApi(vertx = vertx, handlers = listOf(GetUserHandler(profiles)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `shows a profile without the email address`() {
    every { profiles.profile(userId = userId, profileId = "$userId") } returns
      User(
        id = userId,
        email = "ala@example.com",
        name = "Ala",
        passwordHash = Secret("hash"),
        color = Color.MINT,
        bio = "Hej",
        verified = true,
        createdAt = Instant.EPOCH,
      )

    val result = api.call(operationId = "getUser", path = "/users/$userId")

    assertEquals(200, result.status)
    assertEquals(JsonObject("""{"id":"$userId","name":"Ala","color":"MINT","bio":"Hej"}"""), JsonObject(result.body))
    verify(exactly = 1) { profiles.profile(userId = userId, profileId = "$userId") }
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
  }

  @Test
  fun `refuses another profile`() {
    every { profiles.profile(userId = userId, profileId = "other") } throws ForbiddenException("not yours")

    assertEquals(403, api.call(operationId = "getUser", path = "/users/other").status)
    verify(exactly = 1) { profiles.profile(userId = userId, profileId = "other") }
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
  }
}
