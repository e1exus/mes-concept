package ru.e1exus.history.infrastructure

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import reactor.core.publisher.Mono
import ru.e1exus.common.application.FieldChange
import ru.e1exus.common.application.actor
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.history.domain.HistoryEvent
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper

@Repository
class R2dbcEventRepository(private val db: DatabaseClient, private val json: ObjectMapper) : EventRepository {
  override fun save(
    type: String,
    details: String,
    orderId: Long?,
    workId: Long?,
    changes: List<FieldChange>,
    reason: String?,
    extended: Boolean,
  ): Mono<Void> = Mono.deferContextual { context ->
    db.sql(
      """
      INSERT INTO event_log (event_type, details, order_id, work_id, actor_id, changes, reason, extended)
      VALUES (:type, :details, :orderId, :workId, :actor, :changes, :reason, :extended)
      """.trimIndent(),
    )
      .bind("type", type).bind("details", details).bindNullable("orderId", orderId).bindNullable("workId", workId)
      .bindNullable("actor", context.actor()?.id)
      .bindNullable("changes", changes.takeIf { it.isNotEmpty() }?.let(json::writeValueAsString))
      .bindNullable("reason", reason).bind("extended", extended).then()
  }

  override fun findByOrder(orderId: Long) = find(orderId, null, true)

  override fun find(orderId: Long?, workId: Long?, extended: Boolean) = db.sql(
    """
    SELECT * FROM event_log WHERE (:extended OR NOT extended)
      AND (CAST(:orderId AS BIGINT) IS NULL OR order_id = :orderId)
      AND (CAST(:workId AS BIGINT) IS NULL OR work_id = :workId)
    ORDER BY created_at, id
    """.trimIndent(),
  )
    .bind("extended", extended).bindNullable("orderId", orderId).bindNullable("workId", workId).map(::event).all()

  private fun event(row: Readable) = HistoryEvent(
    row.column("id"),
    row.column("event_type"),
    row.get("order_id", Long::class.javaObjectType),
    row.get("work_id", Long::class.javaObjectType),
    row.get("actor_id", Long::class.javaObjectType),
    row.column("details"),
    row.column("created_at"),
    row.get("changes", String::class.java)?.let { json.readValue(it, object : TypeReference<List<FieldChange>>() {}) }.orEmpty(),
    row.get("reason", String::class.java),
  )
}
