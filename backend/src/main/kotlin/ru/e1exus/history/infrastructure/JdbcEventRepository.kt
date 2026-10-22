package ru.e1exus.history.infrastructure

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.history.domain.HistoryEvent
import java.time.OffsetDateTime

@Repository
class JdbcEventRepository(
  private val jdbc: JdbcTemplate
) : EventRepository {

  private val mapper = RowMapper { rs, _ ->
    HistoryEvent(
      rs.getLong("id"),
      rs.getString("event_type"),
      rs.getObject("order_id") as Long?,
      rs.getObject("work_id") as Long?,
      rs.getObject("actor_id") as Long?,
      rs.getString("details"),
      rs.getObject("created_at", OffsetDateTime::class.java)
    )
  }

  override fun save(
    type: String,
    details: String,
    orderId: Long?,
    workId: Long?
  ) {
    jdbc.update(
      """
        INSERT INTO event_log
          (event_type, details, order_id, work_id)
        VALUES (?, ?, ?, ?)
      """.trimIndent(),
      type, details, orderId, workId
    )
  }

  override fun findByOrder(orderId: Long): List<HistoryEvent> =
    jdbc.query(
      """
        SELECT * FROM event_log
        WHERE order_id = ?
        ORDER BY created_at, id
      """.trimIndent(),
      mapper,
      orderId
    )
}