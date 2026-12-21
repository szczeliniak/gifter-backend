package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.Greeting
import pl.szczeliniak.gifter.core.port.inbound.GetHelloWorldUseCase

class GetHelloWorldService : GetHelloWorldUseCase {
  override fun getHelloWorld(): Greeting = Greeting("Hello, World!")
}
