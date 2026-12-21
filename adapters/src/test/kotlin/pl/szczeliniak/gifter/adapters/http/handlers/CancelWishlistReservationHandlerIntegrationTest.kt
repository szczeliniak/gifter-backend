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
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class CancelWishlistReservationHandlerIntegrationTest {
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
        handlers = listOf(CancelWishlistReservationHandler(reservations)),
        authentication = authentication,
        headers = SIGNED_IN,
      )
  }

  @Test
  fun `cancels a reservation, and answers 404 for one of somebody else`() {
    every { reservations.cancel(userId = userId, itemId = "$itemId", reservationId = "other") } throws NotFoundException("other")
    val path = "/wishlist-items/$itemId/reservations"

    assertEquals(204, api.call(operationId = "cancelWishlistReservation", path = "$path/$reservationId").status)
    assertEquals(404, api.call(operationId = "cancelWishlistReservation", path = "$path/other").status)

    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { reservations.cancel(userId = userId, itemId = "$itemId", reservationId = "$reservationId") }
    verify(exactly = 1) { reservations.cancel(userId = userId, itemId = "$itemId", reservationId = "other") }
  }
}
