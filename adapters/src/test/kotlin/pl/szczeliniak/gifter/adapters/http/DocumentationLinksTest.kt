package pl.szczeliniak.gifter.adapters.http

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

private val LINK = Regex("""\[[^]]*]\(([^)\s]+)\)""")
private val HEADING = Regex("""^#{1,6}\s+(.*)$""")

class DocumentationLinksTest {
  private val root: Path = listOf(Path.of("."), Path.of("..")).first { Files.exists(it.resolve("README.md")) }

  private val documents: List<Path> =
    listOf(root.resolve("README.md")) +
      Files.list(root.resolve("docs")).use { files -> files.filter { it.toString().endsWith(".md") }.toList() }

  private fun slug(heading: String): String =
    heading
      .trim()
      .lowercase()
      .replace(Regex("""[^\p{L}\p{N}\s_-]"""), "")
      .replace(' ', '-')

  private fun anchors(file: Path): Set<String> {
    var fenced = false
    val found = mutableListOf<String>()
    Files.readAllLines(file).forEach { line ->
      if (line.startsWith("```")) fenced = !fenced
      if (!fenced) HEADING.find(line)?.let { found += slug(it.groupValues[1]) }
    }
    return found.toSet()
  }

  private fun links(file: Path): List<String> =
    Files
      .readAllLines(file)
      .flatMap { line -> LINK.findAll(line).map { it.groupValues[1] }.toList() }
      .filterNot { it.startsWith("http://") || it.startsWith("https://") }

  @Test
  fun `points every relative link to an existing file and heading`() {
    assertTrue(documents.size >= 4, "${documents.size} documents")
    documents.forEach { document ->
      links(document).forEach { link ->
        val target = link.substringBefore('#')
        val anchor = link.substringAfter('#', "")
        val file = if (target.isEmpty()) document else document.resolveSibling(target).normalize()
        assertTrue(Files.exists(file), "$document: $link points to a missing file")
        if (anchor.isNotEmpty()) assertTrue(anchor in anchors(file), "$document: $link points to a missing heading")
      }
    }
  }

  @Test
  fun `numbers its slugs like GitHub does`() {
    assertEquals("behind-a-reverse-proxy", slug("Behind a reverse proxy"))
    assertEquals("getuser", slug("`getUser`"))
  }
}
