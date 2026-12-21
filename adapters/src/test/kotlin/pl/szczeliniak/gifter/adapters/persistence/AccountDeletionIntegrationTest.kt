package pl.szczeliniak.gifter.adapters.persistence

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import pl.szczeliniak.gifter.core.domain.AccessToken
import pl.szczeliniak.gifter.core.domain.EmailToken
import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import pl.szczeliniak.gifter.core.domain.FriendRequest
import pl.szczeliniak.gifter.core.domain.GiftCounts
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.ReserveResult
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AccountDeletionIntegrationTest {
  private lateinit var database: Database
  private val users by lazy { JdbiUserRepository(database) }
  private val friends by lazy { JdbiFriendRepository(database) }
  private val items by lazy { JdbiWishlistRepository(database) }
  private val reservations by lazy { JdbiReservationRepository(database) }
  private val gifts by lazy { JdbiGiftRepository(database) }
  private val logins by lazy { JdbiAccessTokenRepository(database) }
  private val emailTokens by lazy { JdbiEmailTokenRepository(database) }
  private val at = Instant.parse("2026-12-21T10:00:00Z")
  private val day = LocalDate.parse("2026-12-21")

  @BeforeAll
  fun open() {
    database = Database(TestDatabase.emptyConfig())
    database.migrate()
  }

  @AfterAll
  fun close() {
    database.close()
  }

  @Test
  fun `deletes the account with its relationships, wishlist, reservations and tokens, and keeps the gifts`() {
    val me = user("Ala")
    val friend = user("Ola")
    val third = user("Ela")
    befriend(me, friend)
    befriend(me, third)
    befriend(friend, third)
    logins.add(token = AccessToken(hash = "login", userId = me.id, expiresAt = at.plusSeconds(60)), passwordHash = me.passwordHash)
    emailTokens.add(EmailToken(hash = "reset", userId = me.id, purpose = EmailTokenPurpose.PASSWORD_RESET, expiresAt = at.plusSeconds(60)))
    friends.addRequest(FriendRequest(id = UUID.randomUUID(), senderId = me.id, recipientEmail = "new@example.com", createdAt = at))
    friends.addRequest(FriendRequest(id = UUID.randomUUID(), senderId = third.id, recipientEmail = me.email, createdAt = at))
    val myWish = item(owner = me, author = me)
    val myGiftToFriend = item(owner = friend, author = friend)
    val mySuggestion = item(owner = friend, author = me)
    val suggestionForMe = item(owner = me, author = friend)
    val kept = item(owner = friend, author = friend)
    listOf(myWish, myGiftToFriend, mySuggestion, suggestionForMe, kept).forEach(items::add)
    val mine = reserve(item = kept, reserver = me, recipient = friend)
    val onMyList = reserve(item = myWish, reserver = friend, recipient = me)
    val ofMySuggestion = reserve(item = mySuggestion, reserver = third, recipient = friend)
    val unrelated = reserve(item = item(owner = third, author = third).also(items::add), reserver = friend, recipient = third)
    val given = reserve(item = myGiftToFriend, reserver = me, recipient = friend)
    val received = reserve(item = item(owner = me, author = me).also(items::add), reserver = friend, recipient = me)
    listOf(
      given,
      received,
    ).forEach { assertTrue(reservations.confirm(id = it, giftId = UUID.randomUUID(), at = Instant.now(), today = day)) }

    assertTrue(users.deleteAccount(userId = me.id, passwordHash = me.passwordHash))

    assertNull(users.findById(me.id))
    assertNull(logins.find("login"))
    assertNull(emailTokens.find(hash = "reset", purpose = EmailTokenPurpose.PASSWORD_RESET))
    assertEquals(listOf(third.id), friends.friendsOf(friend.id).map { it.id })
    assertEquals(emptyList<Any>(), friends.requestsReceivedBy(email = me.email, request = EVERYTHING).items)
    assertEquals(emptyList<Any>(), friends.requestsSentBy(third.id))
    assertEquals(listOf(kept), items.itemsOf(ownerId = friend.id, request = EVERYTHING).items)
    assertNull(items.find(mySuggestion.id))
    assertNull(items.find(suggestionForMe.id))
    assertNull(reservations.find(mine))
    assertNull(reservations.find(onMyList))
    assertEquals(
      unrelated,
      reservations
        .reservationsOf(userId = friend.id, filter = ReservationFilter.ALL, today = day, request = EVERYTHING)
        .items
        .single { it.reservation.id == unrelated }
        .reservation.id,
    )
    assertEquals(
      listOf(
        ofMySuggestion,
      ),
      reservations.reservationsOf(userId = third.id, filter = ReservationFilter.ALL, today = day, request = EVERYTHING).items.map {
        it.reservation.id
      },
    )
    assertFalse(
      reservations
        .reservationsOf(
          userId = third.id,
          filter = ReservationFilter.ALL,
          today = day,
          request = EVERYTHING,
        ).items
        .single()
        .itemExists,
    )
    assertEquals(listOf(null, null), gifts.giftsOf(userId = friend.id, request = EVERYTHING).items.map { it.otherPersonName })
    assertEquals(GiftCounts(received = 1, given = 1), gifts.countsOf(friend.id))
  }

  @Test
  fun `leaves everything when the password is not the current one`() {
    val me = user("Ala")
    val friend = user("Ola")
    befriend(me, friend)

    assertFalse(users.deleteAccount(userId = me.id, passwordHash = Secret("another")))

    assertEquals(me, users.findById(me.id))
    assertTrue(friends.areFriends(userId = me.id, otherId = friend.id))
  }

  @Test
  fun `removes a gift when both accounts of it are deleted`() {
    val giver = user("Ala")
    val receiver = user("Ola")
    val reservation = reserve(item = item(owner = receiver, author = receiver).also(items::add), reserver = giver, recipient = receiver)
    assertTrue(reservations.confirm(id = reservation, giftId = UUID.randomUUID(), at = Instant.now(), today = day))

    assertTrue(users.deleteAccount(userId = giver.id, passwordHash = giver.passwordHash))
    assertEquals(1, gifts.giftsOf(userId = receiver.id, request = EVERYTHING).items.size)
    assertTrue(users.deleteAccount(userId = receiver.id, passwordHash = receiver.passwordHash))

    val remaining =
      database.jdbi.withHandle<Int, RuntimeException> {
        it
          .createQuery(
            "SELECT count(*) FROM gifts WHERE name = 'x' AND giver_id IS NULL AND receiver_id IS NULL",
          ).mapTo(Int::class.java)
          .one()
      }
    assertEquals(0, remaining)
  }

  private fun befriend(
    one: User,
    other: User,
  ) = database.befriend(one = one, other = other)

  private fun item(
    owner: User,
    author: User,
  ) = WishlistItem(
    id = UUID.randomUUID(),
    ownerId = owner.id,
    authorId = author.id,
    name = "x",
    description = "",
    kind = if (owner == author) WishlistItemKind.WISH else WishlistItemKind.SUGGESTION,
    createdAt = at,
  )

  private fun reserve(
    item: WishlistItem,
    reserver: User,
    recipient: User,
  ): UUID {
    befriend(one = reserver, other = recipient)
    val reservation =
      Reservation(
        id = UUID.randomUUID(),
        itemId = item.id,
        reserverId = reserver.id,
        recipientId = recipient.id,
        name = "x",
        description = "",
        date = day,
        createdAt = at,
      )
    assertEquals(ReserveResult.RESERVED, reservations.reserve(reservation = reservation, today = day))
    return reservation.id
  }

  private fun user(name: String) = database.addUser(name = name, passwordHash = Secret("hash-$name"))
}
