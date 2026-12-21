package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.util.UUID

internal fun UserRepository.require(userId: UUID): User = findById(userId) ?: throw NotFoundException("Unknown user")
