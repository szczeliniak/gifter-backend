package pl.szczeliniak.gifter.core.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class TodayTest {
  @Test
  fun `changes the day at midnight in Warsaw, in winter and in summer`() {
    assertEquals(LocalDate.parse("2026-12-23"), today("2026-12-23T22:59:59Z"))
    assertEquals(LocalDate.parse("2026-12-24"), today("2026-12-23T23:00:00Z"))
    assertEquals(LocalDate.parse("2026-06-23"), today("2026-06-23T21:59:59Z"))
    assertEquals(LocalDate.parse("2026-06-24"), today("2026-06-23T22:00:00Z"))
  }

  private fun today(instant: String): LocalDate = Clock.fixed(Instant.parse(instant), ZoneOffset.UTC).today()
}
