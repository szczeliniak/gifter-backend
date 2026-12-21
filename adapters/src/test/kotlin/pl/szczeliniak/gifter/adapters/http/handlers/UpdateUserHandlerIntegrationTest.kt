package pl.szczeliniak.gifter.adapters.http.handlers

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
import pl.szczeliniak.gifter.adapters.http.signedInAuthentication
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase

@ExtendWith(VertxExtension::class)
class UpdateUserHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val profiles = mockk<ProfileUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api = TestApi(vertx = vertx, handlers = listOf(UpdateUserHandler(profiles)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `updates a profile and refuses an unknown color`() {
    fun update(color: String) =
      api.call(operationId = "updateUser", path = "/users/$userId", json = """{"name":"Ola","color":"$color","bio":""}""")

    assertEquals(204, update("PINK").status)
    assertEquals(400, update("BLACK").status)
    verify(exactly = 1) { profiles.update(userId = userId, profileId = "$userId", name = "Ola", color = Color.PINK, bio = "") }
    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
  }
}
