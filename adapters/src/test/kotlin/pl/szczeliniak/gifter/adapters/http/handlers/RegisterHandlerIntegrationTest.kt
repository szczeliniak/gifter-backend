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
import pl.szczeliniak.gifter.adapters.http.AccountLimits
import pl.szczeliniak.gifter.adapters.http.RateAttempt
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.port.inbound.RegistrationUseCase

@ExtendWith(VertxExtension::class)
class RegisterHandlerIntegrationTest {
  private val registration = mockk<RegistrationUseCase>(relaxUnitFun = true)
  private val limiter = mockk<RateLimiter>(relaxUnitFun = true)
  private val account = """{"name":"Ala","email":"ala@łódź.pl","password":"password1"}"""
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(vertx = vertx, handlers = listOf(RegisterHandler(registration = registration, limiter = limiter)), authentication = mockk())
  }

  @Test
  fun `registers an account, counting the attempt per address`() {
    val result = api.call(operationId = "register", path = "/auth/register", json = account)

    assertEquals(201, result.status)
    verify(exactly = 1) {
      limiter.acquireAll(
        listOf(
          RateAttempt(limit = AccountLimits.mailByClient("register"), key = "127.0.0.1"),
          RateAttempt(limit = AccountLimits.mailByEmail("register"), key = "ala@łódź.pl"),
        ),
      )
    }
    verify(exactly = 0) { limiter.acquire(limit = any(), key = any()) }
    verify(exactly = 1) { registration.register(name = "Ala", email = "ala@łódź.pl", password = "password1") }
  }

  @Test
  fun `answers a taken address with a conflict`() {
    every { registration.register(name = any(), email = any(), password = any()) } throws ConflictException("taken")

    val result = api.call(operationId = "register", path = "/auth/register", json = account)

    assertEquals(409, result.status)
    verify(exactly = 1) { registration.register(name = "Ala", email = "ala@łódź.pl", password = "password1") }
  }

  @Test
  fun `refuses a request the specification does not allow`() {
    val result = api.call(operationId = "register", path = "/auth/register", json = """{"name":"Ala"}""")

    assertEquals(400, result.status)
    verify(exactly = 0) { registration.register(name = any(), email = any(), password = any()) }
  }

  @Test
  fun `takes a password of 256 characters and refuses a longer one`() {
    fun register(password: String) =
      api.call(operationId = "register", path = "/auth/register", json = """{"name":"Ala","email":"ala@łódź.pl","password":"$password"}""")

    assertEquals(201, register("a".repeat(256)).status)
    assertEquals(400, register("a".repeat(257)).status)
    verify(exactly = 1) { registration.register(name = "Ala", email = "ala@łódź.pl", password = "a".repeat(256)) }
    verify(exactly = 0) { registration.register(name = any(), email = any(), password = "a".repeat(257)) }
  }
}
