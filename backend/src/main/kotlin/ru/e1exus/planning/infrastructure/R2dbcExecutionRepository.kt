package ru.e1exus.planning.infrastructure

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.domain.Execution
import ru.e1exus.planning.domain.ExecutionParticipant
import ru.e1exus.planning.domain.ExecutionStatus
import java.time.LocalDate
import java.time.LocalTime

@Repository
class R2dbcExecutionRepository(private val db: DatabaseClient) : ExecutionRepository {
  override fun create(workId: Long, creatorId: Long, date: LocalDate, start: LocalTime, end: LocalTime) = db.sql(
    """
      INSERT INTO executions (work_id, creator_id, date, start_time, end_time)
      VALUES (:workId, :creatorId, :date, :start, :end) RETURNING id
    """.trimIndent(),
  )
    .bind("workId", workId).bind("creatorId", creatorId).bind("date", date)
    .bind("start", start).bind("end", end).map { it.column<Long>("id") }.one()

  override fun find(id: Long) = db.sql("SELECT * FROM executions WHERE id = :id").bind("id", id).map(::execution).one()

  override fun findForUpdate(id: Long) = db.sql("SELECT * FROM executions WHERE id = :id FOR UPDATE").bind("id", id).map(::execution).one()

  override fun findByWork(workId: Long) = db.sql("SELECT * FROM executions WHERE work_id = :workId ORDER BY id")
    .bind("workId", workId).map(::execution).all()

  override fun findParticipants(executionId: Long) = db.sql("SELECT * FROM execution_participants WHERE execution_id = :executionId ORDER BY employee_id")
    .bind("executionId", executionId).map { row ->
      ExecutionParticipant(
        row.column("execution_id"),
        row.column("employee_id"),
        row.get("accepted", Boolean::class.javaObjectType),
      )
    }.all()

  override fun addParticipant(executionId: Long, employeeId: Long, accepted: Boolean?) = db.sql(
    """
      INSERT INTO execution_participants (execution_id, employee_id, accepted)
      VALUES (:executionId, :employeeId, :accepted)
    """.trimIndent(),
  )
    .bind("executionId", executionId).bind("employeeId", employeeId).bindNullable("accepted", accepted).then()

  override fun respond(executionId: Long, employeeId: Long, accepted: Boolean) = db.sql(
    """
      UPDATE execution_participants SET accepted = :accepted
      WHERE execution_id = :executionId AND employee_id = :employeeId
    """.trimIndent(),
  )
    .bind("executionId", executionId).bind("employeeId", employeeId).bind("accepted", accepted).then()

  override fun updateStatus(id: Long, status: ExecutionStatus, reason: String?) = db.sql("UPDATE executions SET status = :status, cancel_reason = :reason WHERE id = :id")
    .bind("status", status.name).bindNullable("reason", reason).bind("id", id).then()

  override fun lockParticipant(employeeId: Long) = db.sql("SELECT pg_advisory_xact_lock(-CAST(:employeeId AS BIGINT))").bind("employeeId", employeeId).then()

  override fun findFutureAgreedByEmployee(employeeId: Long) = db.sql(
    """
      SELECT e.* FROM executions e
      JOIN execution_participants p ON p.execution_id = e.id
      WHERE p.employee_id = :employeeId AND e.status = 'AGREED'
        AND e.date + e.start_time > :now
        AND NOT EXISTS (SELECT 1 FROM execution_results r WHERE r.execution_id = e.id)
      ORDER BY e.id
    """.trimIndent(),
  ).bind("now", java.time.LocalDateTime.now()).bind("employeeId", employeeId).map(::execution).all()

  override fun findFutureSessions(employeeId: Long) = db.sql(
    """
    SELECT e.* FROM executions e JOIN execution_participants p ON p.execution_id = e.id
    WHERE p.employee_id = :employee AND e.status IN ('PROPOSED', 'AGREED')
      AND e.date + e.start_time > :now
      AND NOT EXISTS (SELECT 1 FROM execution_results r WHERE r.execution_id = e.id)
    ORDER BY e.id
    """.trimIndent(),
  ).bind("now", java.time.LocalDateTime.now()).bind("employee", employeeId).map(::execution).all()

  override fun findByDate(date: LocalDate, employeeId: Long?) = db.sql(
    """
    SELECT e.* FROM executions e WHERE e.date = :date AND e.status IN ('PROPOSED', 'AGREED')
      AND (CAST(:employee AS BIGINT) IS NULL OR EXISTS (
        SELECT 1 FROM execution_participants p WHERE p.execution_id = e.id AND p.employee_id = :employee
      ))
    ORDER BY e.start_time, e.id
    """.trimIndent(),
  ).bind("date", date).bindNullable("employee", employeeId).map(::execution).all()

  override fun hasConflict(employeeId: Long, date: LocalDate, start: LocalTime, end: LocalTime, excludeId: Long?) = db.sql(
    """
      SELECT EXISTS (
        SELECT 1 FROM executions e
        JOIN execution_participants p ON p.execution_id = e.id
        WHERE p.employee_id = :employeeId AND e.status = 'AGREED' AND e.date = :date
          AND e.start_time < :end AND e.end_time > :start
          AND (CAST(:excludeId AS BIGINT) IS NULL OR e.id <> :excludeId)
      ) AS has_conflict
    """.trimIndent(),
  )
    .bind("employeeId", employeeId).bind("date", date).bind("end", end).bind("start", start)
    .bindNullable("excludeId", excludeId).map { it.column<Boolean>("has_conflict") }.one()

  private fun execution(row: Readable) = Execution(
    row.column("id"),
    row.column("work_id"),
    row.column("creator_id"),
    row.column("date"),
    row.column("start_time"),
    row.column("end_time"),
    ExecutionStatus.valueOf(row.column("status")),
    row.get("cancel_reason", String::class.java),
  )
}
