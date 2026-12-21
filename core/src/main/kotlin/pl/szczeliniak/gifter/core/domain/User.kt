package pl.szczeliniak.gifter.core.domain

import java.time.Instant
import java.util.UUID

enum class Color { SAGE, PEACH, LAVENDER, BLUE, PINK, MINT, YELLOW, CORAL }

data class User(
  val id: UUID,
  val email: String,
  val name: String,
  val passwordHash: Secret,
  val color: Color,
  val bio: String,
  val verified: Boolean,
  val createdAt: Instant,
)
