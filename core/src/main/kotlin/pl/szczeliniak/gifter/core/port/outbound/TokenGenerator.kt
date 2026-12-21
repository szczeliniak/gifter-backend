package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.Secret

fun interface TokenGenerator {
  fun newToken(): Secret
}
