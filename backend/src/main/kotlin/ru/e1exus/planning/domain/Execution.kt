package ru.e1exus.planning.domain

import java.time.LocalDate
import java.time.LocalTime

enum class ExecutionStatus {
  PROPOSED,
  AGREED,
  CANCELLED,
}

data class Execution(
  val id: Long,
  val workId: Long,
  val creatorId: Long,
  val date: LocalDate,
  val startTime: LocalTime,
  val endTime: LocalTime,
  val status: ExecutionStatus,
  val cancelReason: String?,
)

data class ExecutionParticipant(
  val executionId: Long,
  val employeeId: Long,
  val accepted: Boolean?,
)

data class ExecutionDetails(
  val execution: Execution,
  val participants: List<ExecutionParticipant>,
)
