package pl.szczeliniak.gifter.adapters.security

import com.password4j.Argon2Function
import com.password4j.Password
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Secret

class SecurityTest {
  @Test
  fun `hashes passwords with salted Argon2id`() {
    val hasher = Argon2PasswordHasher()

    val first = hasher.hash(Secret("password1"))
    val second = hasher.hash(Secret("password1"))

    assertNotEquals(first, second)
    assertTrue(first.value.startsWith("\$argon2id\$v=19\$m=19456,t=2,p=1\$"), first.value)
    val stored = Argon2Function.getInstanceFromHash(first.value)
    assertTrue(Password.check("password1", first.value).with(stored))
    assertFalse(Password.check("password2", first.value).with(stored))
  }

  @Test
  fun `accepts only the password a hash was made from`() {
    val hasher = Argon2PasswordHasher()
    val hash = hasher.hash(Secret("password1"))

    assertTrue(hasher.verify(password = Secret("password1"), hash = hash))
    assertFalse(hasher.verify(password = Secret("password2"), hash = hash))
  }

  @Test
  fun `generates long tokens that are safe in an address and do not repeat`() {
    val generator = RandomTokenGenerator()

    val tokens = List(100) { generator.newToken().value }

    assertTrue(tokens.all { it.matches(Regex("[A-Za-z0-9_-]{43}")) }, tokens.first())
    assertTrue(tokens.toSet().size == tokens.size)
  }
}
