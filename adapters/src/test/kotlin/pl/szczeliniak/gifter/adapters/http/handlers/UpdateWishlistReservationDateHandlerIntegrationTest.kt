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
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class UpdateWishlistReservationDateHandlerIntegrationTest {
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
        handlers = listOf(UpdateWishlistReservationDateHandler(reservations)),
        authentication = authentication,
        headers = SIGNED_IN,
      )
  }

  @Test
  fun `changes the date, and answers 409 as the use case does for a reservation that is gone`() {
    every { reservations.changeDate(userId = userId, itemId = "$itemId", reservationId = "gone", date = "2027-01-05") } throws
      ConflictException("gone")
    val path = "/wishlist-items/$itemId/reservations"

    fun change(id: Any) =
      api.call(operationId = "updateWishlistReservationDate", path = "$path/$id", json = """{"date":"2027-01-05"}""").status

    assertEquals(204, change(reservationId))
    assertEquals(409, change("gone"))

    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) {
      reservations.changeDate(userId = userId, itemId = "$itemId", reservationId = "$reservationId", date = "2027-01-05")
    }
    verify(exactly = 1) { reservations.changeDate(userId = userId, itemId = "$itemId", reservationId = "gone", date = "2027-01-05") }
  }
}
