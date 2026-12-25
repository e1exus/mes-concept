package ru.e1exus.planning.domain

import java.time.OffsetDateTime

enum class ResultType {
  NOT_STARTED,
  WORKED,
  COMPLETED,
}

data class ExecutionResult(
  val id: Long,
  val executionId: Long,
  val employeeId: Long,
  val result: ResultType,
  val report: String?,
  val reason: String?,
  val createdAt: OffsetDateTime,
)
