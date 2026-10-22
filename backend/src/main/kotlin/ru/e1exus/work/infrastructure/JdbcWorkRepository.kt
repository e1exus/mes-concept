package ru.e1exus.work.infrastructure

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import ru.e1exus.work.application.port.WorkRepository
import ru.e1exus.work.domain.Work
import ru.e1exus.work.domain.WorkStatus
import java.sql.Date
import java.time.LocalDate

@Repository
class JdbcWorkRepository(
  private val jdbc: JdbcTemplate
) : WorkRepository {

  private val mapper = RowMapper { rs, _ ->
    Work(
      rs.getLong("id"),
      rs.getLong("order_id"),
      rs.getString("stage"),
      rs.getString("title"),
      rs.getString("description"),
      rs.getDate("deadline")?.toLocalDate(),
      rs.getInt("min_participants"),
      WorkStatus.valueOf(rs.getString("status"))
    )
  }

  override fun create(
    orderId: Long,
    stage: String,
    title: String,
    description: String?,
    deadline: LocalDate?,
    minParticipants: Int
  ): Long = jdbc.queryForObject(
    """
      INSERT INTO works (order_id, stage, title, description, deadline, min_participants, status)
      VALUES (?, ?, ?, ?, ?, ?, 'NOT_STARTED')
      RETURNING id
    """.trimIndent(),
    Long::class.java,
    orderId, stage, title, description, deadline?.let { Date.valueOf(it) }, minParticipants
  )!!

  override fun find(id: Long): Work? =
    jdbc.query("SELECT * FROM works WHERE id = ?", mapper, id).firstOrNull()

  override fun findForUpdate(id: Long): Work? =
    jdbc.query("SELECT * FROM works WHERE id = ? FOR UPDATE", mapper, id).firstOrNull()

  override fun findByOrder(orderId: Long): List<Work> =
    jdbc.query("SELECT * FROM works WHERE order_id = ? ORDER BY id", mapper, orderId)

  override fun update(
    id: Long,
    stage: String,
    title: String,
    description: String?,
    deadline: LocalDate?,
    minParticipants: Int
  ) {
    jdbc.update(
      """
        UPDATE works
        SET stage = ?, title = ?, description = ?, deadline = ?, min_participants = ?
        WHERE id = ?
      """.trimIndent(),
      stage, title, description, deadline?.let { Date.valueOf(it) }, minParticipants, id
    )
  }

  override fun updateStatus(id: Long, status: WorkStatus) {
    jdbc.update("UPDATE works SET status = ? WHERE id = ?", status.name, id)
  }
}