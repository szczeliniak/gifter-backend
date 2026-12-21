package pl.szczeliniak.gifter.core.domain

import java.time.LocalDate
import java.util.UUID

enum class GiftDirection { GIVEN, RECEIVED }

data class Gift(
  val id: UUID,
  val direction: GiftDirection,
  val otherPersonName: String?,
  val name: String,
  val description: String,
  val date: LocalDate,
)

data class GiftCounts(
  val received: Int,
  val given: Int,
)
