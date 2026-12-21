package pl.szczeliniak.gifter.core.domain

import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

val APP_ZONE: ZoneId = ZoneId.of("Europe/Warsaw")

fun Clock.today(): LocalDate = LocalDate.now(withZone(APP_ZONE))
