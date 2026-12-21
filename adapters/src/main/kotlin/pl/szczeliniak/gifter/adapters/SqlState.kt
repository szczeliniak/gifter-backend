package pl.szczeliniak.gifter.adapters

import java.sql.SQLException

internal const val LOCK_TIMEOUT = "55P03"
internal const val STATEMENT_TIMEOUT = "57014"
private const val MAX_CAUSES = 10

internal fun sqlState(failure: Throwable): String? =
  generateSequence(failure) { it.cause?.takeIf { cause -> cause !== it } }
    .take(MAX_CAUSES)
    .filterIsInstance<SQLException>()
    .firstNotNullOfOrNull { it.sqlState }

internal fun isDatabaseTimeout(failure: Throwable): Boolean = sqlState(failure).let { it == LOCK_TIMEOUT || it == STATEMENT_TIMEOUT }
