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
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class ReserveWishlistItemHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val reservations = mockk<ReservationUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val itemId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private val reservationId = UUID.fromString("0c9e6a40-8b86-4d01-b42d-00c04fc964aa")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(ReserveWishlistItemHandler(reservations)),
        authentication = authentication,
        headers = SIGNED_IN,
      )
  }

  @Test
  fun `reserves an item, and answers as the use case does for a taken or unknown one`() {
    every { reservations.reserve(userId = userId, itemId = "taken", date = "2026-12-31") } throws ConflictException("taken")
    every { reservations.reserve(userId = userId, itemId = "other", date = "2026-12-31") } throws NotFoundException("unknown")
    every { reservations.reserve(userId = userId, itemId = "$reservationId", date = "2026-12-31") } throws InvalidInputException("date")

    fun reserve(id: Any) =
      api.call(operationId = "reserveWishlistItem", path = "/wishlist-items/$id/reservations", json = """{"date":"2026-12-31"}""").status

    assertEquals(204, reserve(itemId))
    assertEquals(409, reserve("taken"))
    assertEquals(404, reserve("other"))
    assertEquals(400, reserve(reservationId))

    verify(exactly = 4) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { reservations.reserve(userId = userId, itemId = "$itemId", date = "2026-12-31") }
    verify(exactly = 1) { reservations.reserve(userId = userId, itemId = "taken", date = "2026-12-31") }
    verify(exactly = 1) { reservations.reserve(userId = userId, itemId = "other", date = "2026-12-31") }
    verify(exactly = 1) { reservations.reserve(userId = userId, itemId = "$reservationId", date = "2026-12-31") }
  }
}
