package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.pageRequest

internal fun RoutingContext.pathId(name: String): String = requireNotNull(pathParam(name)) { "The path has no $name" }

internal fun person(person: Person): JsonObject =
  JsonObject()
    .put("id", person.id.toString())
    .put("name", person.name)
    .put("color", person.color.name)
    .put("bio", person.bio)

internal fun personWithEmail(person: Person): JsonObject = person(person).put("email", person.email)

internal fun capabilities(vararg names: String): JsonArray = JsonArray(names.toList())

internal fun capabilities(vararg allowed: Pair<String, Boolean>): JsonArray = JsonArray(allowed.filter { it.second }.map { it.first })

internal fun RoutingContext.pageRequest(): PageRequest = pageRequest(limit = number(name = "limit"), offset = number(name = "offset"))

private fun RoutingContext.number(name: String): Int? =
  queryParam(name).firstOrNull()?.let { it.toIntOrNull() ?: throw InvalidInputException("$name is not a number") }

internal fun pageInfo(page: Page<*>): JsonObject =
  JsonObject().put("total", page.total).put("limit", page.request.limit).put("offset", page.request.offset)
