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
import pl.szczeliniak.gifter.adapters.http.signedInAuthentication
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class AcceptFriendRequestHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val requests = mockk<FriendRequestUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val requestId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(vertx = vertx, handlers = listOf(AcceptFriendRequestHandler(requests)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `accepts a request, and answers 404 for one of somebody else`() {
    every { requests.accept(userId = userId, requestId = "other") } throws NotFoundException("unknown")

    assertEquals(204, api.call(operationId = "acceptFriendRequest", path = "/friends/requests/$requestId").status)
    assertEquals(404, api.call(operationId = "acceptFriendRequest", path = "/friends/requests/other").status)

    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { requests.accept(userId = userId, requestId = "$requestId") }
    verify(exactly = 1) { requests.accept(userId = userId, requestId = "other") }
  }
}
