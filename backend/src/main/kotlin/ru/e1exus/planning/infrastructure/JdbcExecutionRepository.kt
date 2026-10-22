package ru.e1exus.planning.infrastructure

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.domain.Execution
import ru.e1exus.planning.domain.ExecutionParticipant
import ru.e1exus.planning.domain.ExecutionStatus
import java.sql.Date
import java.sql.Time
import java.time.LocalDate
import java.time.LocalTime

@Repository
class JdbcExecutionRepository(
  private val jdbc: JdbcTemplate
) : ExecutionRepository {

  private val mapper = RowMapper { rs, _ ->
    Execution(
      rs.getLong("id"),
      rs.getLong("work_id"),
      rs.getLong("creator_id"),
      rs.getDate("date").toLocalDate(),
      rs.getTime("start_time").toLocalTime(),
      rs.getTime("end_time").toLocalTime(),
      ExecutionStatus.valueOf(rs.getString("status")),
      rs.getString("cancel_reason")
    )
  }

  override fun create(
    workId: Long,
    creatorId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime
  ): Long = jdbc.queryForObject(
    """
      INSERT INTO executions (work_id, creator_id, date, start_time, end_time)
      VALUES (?, ?, ?, ?, ?)
      RETURNING id
    """.trimIndent(),
    Long::class.java,
    workId, creatorId, Date.valueOf(date), Time.valueOf(start), Time.valueOf(end)
  )!!

  override fun find(id: Long): Execution? =
    jdbc.query("SELECT * FROM executions WHERE id = ?", mapper, id).firstOrNull()

  override fun findForUpdate(id: Long): Execution? =
    jdbc.query("SELECT * FROM executions WHERE id = ? FOR UPDATE", mapper, id).firstOrNull()

  override fun findByWork(workId: Long): List<Execution> =
    jdbc.query("SELECT * FROM executions WHERE work_id = ? ORDER BY id", mapper, workId)

  override fun findParticipants(executionId: Long): List<ExecutionParticipant> =
    jdbc.query(
      "SELECT * FROM execution_participants WHERE execution_id = ? ORDER BY employee_id",
      RowMapper { rs, _ ->
        ExecutionParticipant(
          rs.getLong("execution_id"),
          rs.getLong("employee_id"),
          rs.getObject("accepted") as Boolean?
        )
      },
      executionId
    )

  override fun addParticipant(executionId: Long, employeeId: Long, accepted: Boolean?) {
    jdbc.update(
      "INSERT INTO execution_participants (execution_id, employee_id, accepted) VALUES (?, ?, ?)",
      executionId, employeeId, accepted
    )
  }

  override fun respond(executionId: Long, employeeId: Long, accepted: Boolean) {
    jdbc.update(
      "UPDATE execution_participants SET accepted = ? WHERE execution_id = ? AND employee_id = ?",
      accepted, executionId, employeeId
    )
  }

  override fun updateStatus(id: Long, status: ExecutionStatus, reason: String?) {
    jdbc.update(
      "UPDATE executions SET status = ?, cancel_reason = ? WHERE id = ?",
      status.name, reason, id
    )
  }

  override fun findAgreedByEmployee(employeeId: Long): List<Execution> =
    jdbc.query(
      """
        SELECT e.* FROM executions e
        JOIN execution_participants p ON p.execution_id = e.id
        WHERE p.employee_id = ? AND e.status = 'AGREED'
          AND e.date >= CURRENT_DATE
        ORDER BY e.id
      """.trimIndent(),
      mapper,
      employeeId
    )


  override fun hasConflict(
    employeeId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    excludeId: Long?
  ): Boolean =
    jdbc.queryForObject(
      """
      SELECT EXISTS (
        SELECT 1 FROM executions e
        JOIN execution_participants p ON p.execution_id = e.id
        WHERE p.employee_id = ?
          AND e.status = 'AGREED'
          AND e.date = ?
          AND e.start_time < ?
          AND e.end_time > ?
          AND (CAST(? AS BIGINT) IS NULL OR e.id <> ?)
      )
    """.trimIndent(),
      Boolean::class.java,
      employeeId,
      Date.valueOf(date),
      Time.valueOf(end),
      Time.valueOf(start),
      excludeId,
      excludeId
    ) ?: false
}