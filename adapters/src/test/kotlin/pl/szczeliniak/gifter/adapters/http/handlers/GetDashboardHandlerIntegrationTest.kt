package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.ContractCheck
import pl.szczeliniak.gifter.adapters.http.startApplicationApi
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.Dashboard
import pl.szczeliniak.gifter.core.domain.FriendSummary
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import pl.szczeliniak.gifter.core.port.inbound.DashboardUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class GetDashboardHandlerIntegrationTest {
  private val userId = UUID.fromString("6f9619ff-8b86-4d01-b42d-00c04fc964ff")
  private val friendId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private val dashboard = mockk<DashboardUseCase>()
  private val authentication = mockk<AuthenticationUseCase> { every { authenticate(Secret("token-1")) } returns userId }

  @Test
  fun `answers with the friends and the counts`(vertx: Vertx) {
    every { dashboard.dashboard(userId) } returns
      Dashboard(
        friends =
          listOf(
            FriendSummary(
              friend = Person(id = friendId, name = "Ola", email = "ola@example.com", color = Color.MINT, bio = "Hej"),
              wishCount = 3,
            ),
          ),
        wishlistCount = 4,
        reservationCount = 2,
      )
    val port = startApplicationApi(vertx = vertx, handlers = listOf(GetDashboardHandler(dashboard)), authentication = authentication)

    val result =
      ContractCheck(vertx).call(
        port = port,
        operationId = "getDashboard",
        path = "/dashboard",
        headers = mapOf("Authorization" to "Bearer token-1"),
      )

    val expected =
      """{"friends":[{"id":"$friendId","name":"Ola","email":"ola@example.com","color":"MINT","bio":"Hej","wishCount":3}],"wishlistCount":4,"reservationCount":2}"""
    assertEquals(200, result.status)
    assertEquals(JsonObject(expected), JsonObject(result.body))
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { dashboard.dashboard(userId) }
  }
}
