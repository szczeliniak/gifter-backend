package pl.szczeliniak.gifter.adapters.security

import com.password4j.Argon2Function
import com.password4j.Password
import com.password4j.types.Argon2
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import java.util.concurrent.Semaphore

private const val MEMORY_KIB = 19_456
private const val PASSES = 2
private const val PARALLELISM = 1
private const val HASH_BYTES = 32
private const val ARGON_VERSION = 0x13
private const val SALT_BYTES = 16

class Argon2PasswordHasher : PasswordHasher {
  private val function =
    Argon2Function.getInstance(MEMORY_KIB, PASSES, PARALLELISM, HASH_BYTES, Argon2.ID, ARGON_VERSION)

  private val slots = Semaphore(Runtime.getRuntime().availableProcessors())

  override fun hash(password: Secret): Secret =
    limited {
      Secret(
        Password
          .hash(password.value)
          .addRandomSalt(SALT_BYTES)
          .with(function)
          .result,
      )
    }

  override fun verify(
    password: Secret,
    hash: Secret,
  ): Boolean = limited { Password.check(password.value, hash.value).with(Argon2Function.getInstanceFromHash(hash.value)) }

  private fun <T> limited(action: () -> T): T {
    slots.acquire()
    try {
      return action()
    } finally {
      slots.release()
    }
  }
}
