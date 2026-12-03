package ru.e1exus.history.infrastructure

import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.history.domain.HistoryEvent

@Repository
class R2dbcEventRepository(private val db: DatabaseClient) : EventRepository {
  override fun save(type: String, details: String, orderId: Long?, workId: Long?) =
    db.sql("""
      INSERT INTO event_log (event_type, details, order_id, work_id)
      VALUES (:type, :details, :orderId, :workId)
    """.trimIndent())
      .bind("type", type).bind("details", details).bindNullable("orderId", orderId).bindNullable("workId", workId).then()

  override fun findByOrder(orderId: Long) =
    db.sql("SELECT * FROM event_log WHERE order_id = :orderId ORDER BY created_at, id")
      .bind("orderId", orderId).map { row ->
        HistoryEvent(
          row.column("id"),
          row.column("event_type"),
          row.get("order_id", Long::class.javaObjectType),
          row.get("work_id", Long::class.javaObjectType),
          row.get("actor_id", Long::class.javaObjectType),
          row.column("details"),
          row.column("created_at")
        )
      }.all()
}
