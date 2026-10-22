package ru.e1exus.planning.infrastructure

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import ru.e1exus.planning.application.port.ExecutionResultRepository
import ru.e1exus.planning.domain.ExecutionResult
import ru.e1exus.planning.domain.ResultType

@Repository
class JdbcExecutionResultRepository(
  private val jdbc: JdbcTemplate
) : ExecutionResultRepository {

  private val mapper = RowMapper { rs, _ ->
    ExecutionResult(
      rs.getLong("id"),
      rs.getLong("execution_id"),
      rs.getLong("employee_id"),
      ResultType.valueOf(rs.getString("result")),
      rs.getString("report"),
      rs.getString("reason"),
      rs.getObject("created_at", java.time.OffsetDateTime::class.java)
    )
  }

  override fun findByExecution(executionId: Long): ExecutionResult? =
    jdbc.query(
      "SELECT * FROM execution_results WHERE execution_id = ?",
      mapper,
      executionId
    ).firstOrNull()

  override fun create(
    executionId: Long,
    employeeId: Long,
    result: ResultType,
    report: String?,
    reason: String?
  ) {
    jdbc.update(
      """
        INSERT INTO execution_results
          (execution_id, employee_id, result, report, reason)
        VALUES (?, ?, ?, ?, ?)
      """.trimIndent(),
      executionId, employeeId, result.name, report, reason
    )
  }
}