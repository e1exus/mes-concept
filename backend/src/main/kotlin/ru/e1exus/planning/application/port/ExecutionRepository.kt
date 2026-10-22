package ru.e1exus.planning.application.port

import ru.e1exus.planning.domain.Execution
import ru.e1exus.planning.domain.ExecutionParticipant
import ru.e1exus.planning.domain.ExecutionStatus
import java.time.LocalDate
import java.time.LocalTime

interface ExecutionRepository {
  fun create(
    workId: Long,
    creatorId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime
  ): Long

  fun find(id: Long): Execution?
  fun findForUpdate(id: Long): Execution?
  fun findByWork(workId: Long): List<Execution>
  fun findParticipants(executionId: Long): List<ExecutionParticipant>
  fun addParticipant(executionId: Long, employeeId: Long, accepted: Boolean?)
  fun respond(executionId: Long, employeeId: Long, accepted: Boolean)
  fun updateStatus(id: Long, status: ExecutionStatus, reason: String? = null)
  fun findAgreedByEmployee(employeeId: Long): List<Execution>
  fun hasConflict(
    employeeId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    excludeId: Long? = null
  ): Boolean
}