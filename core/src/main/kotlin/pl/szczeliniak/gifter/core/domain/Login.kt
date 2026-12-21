package pl.szczeliniak.gifter.core.domain

data class Login(
  val token: Secret,
  val user: User,
)
