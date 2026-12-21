package pl.szczeliniak.gifter.core.domain

data class Limits(
  val wishes: Int = 200,
  val suggestionsPerList: Int = 100,
  val friends: Int = 500,
  val sentRequests: Int = 100,
  val liveReservations: Int = 100,
) {
  init {
    require(listOf(wishes, suggestionsPerList, friends, sentRequests, liveReservations).all { it >= 1 }) { "a limit is at least 1" }
  }
}

enum class AddItemResult { ADDED, FULL, NOT_FRIENDS }

enum class AddRequestResult { ADDED, DUPLICATE, FULL }

enum class AcceptResult { ACCEPTED, UNKNOWN, FULL }
