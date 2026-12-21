package pl.szczeliniak.gifter.core.domain

import java.util.UUID

fun parseId(value: String): UUID =
  runCatching { UUID.fromString(value) }
    .getOrNull()
    ?.takeIf { it.toString().equals(other = value, ignoreCase = true) }
    ?: throw NotFoundException("Unknown id")
