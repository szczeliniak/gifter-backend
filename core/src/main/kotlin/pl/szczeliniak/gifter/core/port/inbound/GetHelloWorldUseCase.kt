package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.Greeting

fun interface GetHelloWorldUseCase {
  fun getHelloWorld(): Greeting
}
