package ru.e1exus.planning.application

import org.springframework.stereotype.Service
import org.springframework.transaction.ReactiveTransactionManager
import org.springframework.transaction.reactive.TransactionalOperator
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import ru.e1exus.employee.infrastructure.StaffClient
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.domain.Execution
import ru.e1exus.planning.domain.ExecutionStatus
import java.time.Duration
import ru.e1exus.common.presentation.requireFutureStart
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class Candidate(val employee: Employee, val available: Boolean, val conflicts: List<Long>) {
  val canParticipate get() = available && conflicts.isEmpty()
}
data class Slot(val date: LocalDate, val startTime: LocalTime, val endTime: LocalTime)
data class AvailabilityConflict(
  val executionId: Long,
  val status: ExecutionStatus,
  val alternatives: List<Slot> = emptyList(),
  val alternativesAvailable: Boolean = true,
)
data class AvailabilityChangeResult<T>(val interval: T, val conflicts: List<AvailabilityConflict>)

@Service
class AvailabilityPlanning(
  private val staff: StaffClient,
  private val executions: ExecutionRepository,
  private val planning: PlanningService,
  transactionManager: ReactiveTransactionManager,
) {
  private val transaction = TransactionalOperator.create(transactionManager)
  fun candidates(date: LocalDate, start: LocalTime, end: LocalTime): Flux<Candidate> {
    requireFutureStart(date, start)
    if (end <= start) throw ConflictException("Время окончания должно быть позже начала")
    return staff.list().flatMapMany { employees ->
      staff.unavailable(employees.map { it.id }, date, start, end).flatMapMany { unavailable ->
        Flux.fromIterable(employees).concatMap { employee ->
          busy(employee.id, date).filter { overlaps(start, end, it.startTime, it.endTime) }.map { it.id }.collectList()
            .map { Candidate(employee, employee.id !in unavailable, it) }
        }
      }
    }
  }

  fun update(employeeId: Long, intervalId: Long, date: LocalDate, start: LocalTime, end: LocalTime): Mono<AvailabilityChangeResult<Availability>> = transaction.transactional(
    executions.lockParticipant(employeeId).then(staff.listAvailability(employeeId)).flatMap { intervals ->
      if (intervals.none { it.id == intervalId && it.date == date && it.startTime == start && date.atTime(end).isAfter(LocalDateTime.now()) }) {
        requireFutureStart(date, start)
      }
      staff.updateAvailability(employeeId, intervalId, date, start, end).flatMap { updated ->
        reconcile(employeeId, intervals.filter { it.id != intervalId } + updated).map { updated to it }
      }
    },
  ).flatMap { (updated, impact) -> suggestions(employeeId, impact).map { AvailabilityChangeResult(updated, it) } }

  fun delete(employeeId: Long, intervalId: Long): Mono<List<AvailabilityConflict>> = transaction.transactional(
    executions.lockParticipant(employeeId).then(staff.listAvailability(employeeId)).flatMap { intervals ->
      staff.deleteAvailability(employeeId, intervalId).then(reconcile(employeeId, intervals.filter { it.id != intervalId }))
    },
  ).flatMap { suggestions(employeeId, it) }

  private data class Impact(val intervals: List<Availability>, val sessions: List<Execution>)

  private fun reconcile(employeeId: Long, intervals: List<Availability>): Mono<Impact> = executions.findFutureSessions(employeeId).filter { session -> intervals.none { covers(it, session.date, session.startTime, session.endTime) } }
    .collectList().flatMap { sessions ->
      Flux.fromIterable(sessions).concatMap {
        if (it.status == ExecutionStatus.AGREED) planning.cancelUnavailableSession(it, employeeId) else Mono.just(it)
      }.collectList().map { Impact(intervals, it) }
    }

  private fun suggestions(employeeId: Long, impact: Impact): Mono<List<AvailabilityConflict>> {
    val conflicts = impact.sessions.map { AvailabilityConflict(it.id, it.status) }
    return Flux.fromIterable(impact.sessions.zip(conflicts)).concatMap { (session, conflict) ->
      alternatives(session, employeeId, impact.intervals).map { conflict.copy(alternatives = it) }
        .onErrorResume(ru.e1exus.common.presentation.UpstreamException::class.java) {
          Mono.just(conflict.copy(alternativesAvailable = false))
        }
    }.collectList().timeout(Duration.ofSeconds(3)).onErrorReturn(
      java.util.concurrent.TimeoutException::class.java,
      conflicts.map { it.copy(alternativesAvailable = false) },
    )
  }

  private fun alternatives(session: Execution, employeeId: Long, updated: List<Availability>): Mono<List<Slot>> {
    val now = LocalDateTime.now()
    val duration = Duration.between(session.startTime, session.endTime)
    return executions.findParticipants(session.id).map { it.employeeId }.collectList().flatMap { ids ->
      Flux.fromIterable(ids).flatMap({ if (it == employeeId) Mono.just(updated) else staff.listAvailability(it) }, 8).collectList()
        .flatMapMany { calendars ->
          val dates = updated.asSequence().map { it.date }.distinct().filter { it >= now.toLocalDate() }.sorted().toList()
          Flux.fromIterable(dates).concatMap { date ->
            Flux.fromIterable(ids).concatMap { busy(it, date) }.filter { it.id != session.id }.collectList().flatMapMany { occupied ->
              val starts = calendars.flatten().filter { it.date == date }.map { it.startTime } +
                occupied.map { it.endTime } + now.toLocalTime().withSecond(0).withNano(0).plusMinutes(1)
              val slots = starts.distinct().sorted().mapNotNull { start ->
                val end = start.plus(duration)
                if (end <= start || !LocalDateTime.of(date, start).isAfter(now)) return@mapNotNull null
                if (calendars.any { day -> day.none { covers(it, date, start, end) } }) return@mapNotNull null
                if (occupied.any { overlaps(start, end, it.startTime, it.endTime) }) return@mapNotNull null
                Slot(date, start, end)
              }
              Flux.fromIterable(slots)
            }
          }
        }.take(3).collectList()
    }
  }

  private fun busy(employeeId: Long, date: LocalDate) = executions.findByDate(date, employeeId).filter { it.status == ExecutionStatus.AGREED }

  private fun covers(it: Availability, date: LocalDate, start: LocalTime, end: LocalTime) = it.date == date && it.startTime <= start && it.endTime >= end

  private fun overlaps(start: LocalTime, end: LocalTime, otherStart: LocalTime, otherEnd: LocalTime) = start < otherEnd && end > otherStart
}
