package pl.szczeliniak.gifter.core.port.outbound

import java.util.UUID

fun interface IdGenerator {
  fun newId(): UUID
}
