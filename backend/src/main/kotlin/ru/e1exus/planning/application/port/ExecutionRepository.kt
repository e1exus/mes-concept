package ru.e1exus.planning.application.port

import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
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
    end: LocalTime,
  ): Mono<Long>

  fun find(id: Long): Mono<Execution>
  fun findForUpdate(id: Long): Mono<Execution>
  fun findByWork(workId: Long): Flux<Execution>
  fun findParticipants(executionId: Long): Flux<ExecutionParticipant>
  fun addParticipant(executionId: Long, employeeId: Long, accepted: Boolean?): Mono<Void>
  fun respond(executionId: Long, employeeId: Long, accepted: Boolean): Mono<Void>
  fun updateStatus(id: Long, status: ExecutionStatus, reason: String? = null): Mono<Void>
  fun lockParticipant(employeeId: Long): Mono<Void>
  fun findFutureAgreedByEmployee(employeeId: Long): Flux<Execution>
  fun findFutureSessions(employeeId: Long): Flux<Execution>
  fun findByDate(date: LocalDate, employeeId: Long?): Flux<Execution>
  fun hasConflict(
    employeeId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    excludeId: Long? = null,
  ): Mono<Boolean>
}
