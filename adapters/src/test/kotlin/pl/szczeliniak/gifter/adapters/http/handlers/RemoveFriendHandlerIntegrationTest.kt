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
import pl.szczeliniak.gifter.core.port.inbound.FriendUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class RemoveFriendHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val friends = mockk<FriendUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val friendId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api = TestApi(vertx = vertx, handlers = listOf(RemoveFriendHandler(friends)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `ends a friendship, and answers 404 for somebody who is not a friend`() {
    every { friends.remove(userId = userId, friendId = "stranger") } throws NotFoundException("not a friend")

    assertEquals(204, api.call(operationId = "removeFriend", path = "/friends/$friendId").status)
    assertEquals(404, api.call(operationId = "removeFriend", path = "/friends/stranger").status)

    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { friends.remove(userId = userId, friendId = "$friendId") }
    verify(exactly = 1) { friends.remove(userId = userId, friendId = "stranger") }
  }
}
