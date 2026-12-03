package ru.e1exus.planning.infrastructure

import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.planning.application.port.ExecutionResultRepository
import ru.e1exus.planning.domain.ExecutionResult
import ru.e1exus.planning.domain.ResultType

@Repository
class R2dbcExecutionResultRepository(private val db: DatabaseClient) : ExecutionResultRepository {
  override fun findByExecution(executionId: Long) =
    db.sql("SELECT * FROM execution_results WHERE execution_id = :executionId").bind("executionId", executionId)
      .map { row ->
        ExecutionResult(
          row.column("id"),
          row.column("execution_id"),
          row.column("employee_id"),
          ResultType.valueOf(row.column("result")),
          row.get("report", String::class.java),
          row.get("reason", String::class.java),
          row.column("created_at")
        )
      }.one()

  override fun create(executionId: Long, employeeId: Long, result: ResultType, report: String?, reason: String?) =
    db.sql("""
      INSERT INTO execution_results (execution_id, employee_id, result, report, reason)
      VALUES (:executionId, :employeeId, :result, :report, :reason)
    """.trimIndent())
      .bind("executionId", executionId).bind("employeeId", employeeId).bind("result", result.name)
      .bindNullable("report", report).bindNullable("reason", reason).then()
}
