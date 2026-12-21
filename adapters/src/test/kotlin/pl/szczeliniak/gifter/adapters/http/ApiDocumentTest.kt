package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.openapi.contract.OpenAPIContract
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

private val METHODS = listOf("get", "post", "put", "delete")

class ApiDocumentTest {
  private val lines: List<String> by lazy {
    val path = listOf(Path.of("docs", "API.md"), Path.of("..", "docs", "API.md")).first { Files.exists(it) }
    Files.readAllLines(path)
  }

  private fun statuses(text: String): List<String> = text.split(',').map { it.trim() }

  private fun overview(): Map<String, List<String>> =
    lines
      .filter { it.startsWith("| [`") }
      .associate { row ->
        val cells = row.split('|').map { it.trim() }
        cells[1].substringAfter("[`").substringBefore("`]") to statuses(cells[3])
      }

  private fun sections(): Map<String, List<String>> {
    val result = linkedMapOf<String, List<String>>()
    var current: String? = null
    lines.forEach { line ->
      when {
        line.startsWith("#### `") -> current = line.removePrefix("#### `").removeSuffix("`")
        line.startsWith("**Statuses:** ") -> {
          val name = checkNotNull(current) { "Statuses without an operation" }
          assertTrue(name !in result, "$name has two Statuses lines")
          result[name] = statuses(line.removePrefix("**Statuses:** "))
        }
      }
    }
    return result
  }

  private fun declared(): Map<String, List<String>> {
    val vertx = Vertx.vertx()
    try {
      val paths =
        OpenAPIContract
          .from(vertx, "openapi.yaml")
          .awaitResult()
          .rawContract
          .getJsonObject("paths")
      return paths
        .fieldNames()
        .filter { it.startsWith("/") }
        .flatMap { name ->
          val item = paths.getJsonObject(name)
          METHODS.filter { item.containsKey(it) }.map { method ->
            val operation: JsonObject = item.getJsonObject(method)
            operation.getString("operationId") to
              operation
                .getJsonObject("responses")
                .fieldNames()
                .filter { it.all(Char::isDigit) }
                .sortedBy { it.toInt() }
          }
        }.toMap()
    } finally {
      vertx.close().awaitResult()
    }
  }

  @Test
  fun `describes every operation of the contract in its own section, and only those`() {
    val declared = declared()

    assertTrue(declared.size > 20, "${declared.size} operations")
    assertEquals(declared.keys.sorted(), sections().keys.sorted())
  }

  @Test
  fun `lists the statuses of the contract in the overview and in each section`() {
    val declared = declared()
    val overview = overview()
    val sections = sections()

    assertEquals(declared.keys.sorted(), overview.keys.sorted())
    declared.forEach { (operation, statuses) ->
      assertEquals(statuses, overview[operation], "overview of $operation")
      assertEquals(statuses, sections[operation], "section of $operation")
    }
  }
}
