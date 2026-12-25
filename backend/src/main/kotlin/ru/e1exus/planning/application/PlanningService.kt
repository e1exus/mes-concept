package ru.e1exus.planning.application

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import ru.e1exus.common.application.change
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.employee.infrastructure.StaffClient
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.notification.Notifications
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.application.port.ExecutionResultRepository
import ru.e1exus.planning.domain.Execution
import ru.e1exus.planning.domain.ExecutionDetails
import ru.e1exus.planning.domain.ExecutionStatus
import ru.e1exus.work.application.port.WorkRepository
import ru.e1exus.work.domain.Work
import ru.e1exus.common.presentation.requireFutureStart
import java.time.LocalDate
import java.time.LocalTime

@Service
class PlanningService(
  private val executions: ExecutionRepository,
  private val staff: StaffClient,
  private val works: WorkRepository,
  private val orders: OrderRepository,
  private val events: EventRepository,
  private val notifications: Notifications,
  private val results: ExecutionResultRepository,
) {
  private val logger = LoggerFactory.getLogger(PlanningService::class.java)

  @Transactional
  fun propose(
    workId: Long,
    creatorId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    participantIds: List<Long>,
  ): Mono<ExecutionDetails> = lockOpenWork(workId).flatMap { work ->
    requireFutureStart(date, start)
    if (end <= start) throw ConflictException("Время окончания должно быть позже начала")
    if (participantIds.distinct().size != participantIds.size) throw ConflictException("Сотрудники не должны повторяться")
    if (participantIds.size < work.minParticipants) throw ConflictException("Недостаточно участников для работы")

    lockParticipants(participantIds)
      .then(checkAvailability(participantIds, date, start, end, creatorId))
      .then(Mono.defer {
        requireFutureStart(date, start)
        executions.create(workId, creatorId, date, start, end)
      })
      .flatMap { id ->
        Flux.fromIterable(participantIds).concatMap { employeeId ->
          executions.addParticipant(id, employeeId, true.takeIf { employeeId == creatorId })
        }.then(events.save("EXECUTION_PROPOSED", "Предложено выполнение $id", work.orderId, workId, extended = true))
          .then(notifications.execution(id, "EXECUTION_INVITED", "Приглашение на сессию $id"))
          .then(agreeIfReady(id, work))
          .then(get(id))
      }
  }.doOnNext { logger.info("Предложена сессия id={}, workId={}, участников={}", it.execution.id, workId, participantIds.size) }

  fun get(id: Long) = executions.find(id).orNotFound("Выполнение не найдено").flatMap(::details)

  fun list(workId: Long) = works.find(workId).orNotFound("Работа не найдена")
    .then(executions.findByWork(workId).collectList())
    .flatMapMany { Flux.fromIterable(it).concatMap(::details) }

  @Transactional
  fun respond(id: Long, employeeId: Long, accepted: Boolean): Mono<ExecutionDetails> = executions.find(id).orNotFound("Выполнение не найдено").flatMap { execution ->
    lockOpenWork(execution.workId).flatMap { work ->
      executions.findParticipants(id).collectList().flatMap { participants ->
        lockParticipants(participants.map { it.employeeId })
          .then(lockExecution(id))
          .flatMap { locked ->
            if (locked.status != ExecutionStatus.PROPOSED) {
              throw ConflictException("На это выполнение больше нельзя ответить")
            }
            val participant = participants.find { it.employeeId == employeeId }
              ?: throw ConflictException("Сотрудник не приглашён")
            if (participant.accepted != null) throw ConflictException("Сотрудник уже ответил на приглашение")

            if (accepted) {
              requireFutureStart(locked.date, locked.startTime)
              acceptInvitation(locked, work, employeeId, participants.map { it.employeeId })
            } else {
              executions.respond(id, employeeId, false)
                .then(events.save("INVITATION_DECLINED", "Сотрудник $employeeId отклонил приглашение", work.orderId, work.id, changes = listOfNotNull(change("accepted", null, false)), extended = true))
                .then(cancelExecution(locked, "Участник отказался"))
            }
          }
      }
    }
  }.then(get(id))

  @Transactional
  fun cancel(id: Long, reason: String): Mono<ExecutionDetails> = lockExecution(id).flatMap { execution ->
    if (execution.status == ExecutionStatus.CANCELLED) throw ConflictException("Выполнение уже отменено")
    results.findByExecution(id).hasElement().flatMap { hasResult ->
      if (hasResult) throw ConflictException("Нельзя отменить выполнение с сохранённым отчётом")
      cancelExecution(execution, reason)
    }
  }.then(get(id))

  fun cancelUnavailable(employeeId: Long): Mono<Void> = executions.lockParticipant(employeeId).then(executions.findFutureAgreedByEmployee(employeeId).collectList())
    .flatMap { sessions ->
      if (sessions.isEmpty()) return@flatMap Mono.empty()

      staff.listAvailability(employeeId).flatMap { intervals ->
        Flux.fromIterable(sessions).filter { session ->
          intervals.none {
            it.date == session.date && it.startTime <= session.startTime && it.endTime >= session.endTime
          }
        }.concatMap { session ->
          cancelUnavailableSession(session, employeeId)
        }.then()
      }
    }

  fun day(date: LocalDate, employeeId: Long?) = executions.findByDate(date, employeeId).collectList()
    .flatMapMany { Flux.fromIterable(it).concatMap(::details) }

  @Transactional
  fun move(
    id: Long,
    creatorId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    ids: List<Long>,
    reason: String,
  ): Mono<ExecutionDetails> = executions.find(id).orNotFound("Выполнение не найдено").flatMap { execution ->
    requireFutureStart(date, start)
    lockOpenWork(execution.workId).flatMap { work ->
      executions.findParticipants(id).map { it.employeeId }.collectList()
        .flatMap { lockParticipants((it + ids).distinct()) }
        .then(cancel(id, reason)).then(propose(work.id, creatorId, date, start, end, ids)).flatMap {
          events.save("EXECUTION_RESCHEDULED", "Сессия $id перенесена в сессию ${it.execution.id}", work.orderId, work.id, reason = reason, extended = true)
            .thenReturn(it)
        }
    }
  }

  fun cancelUnavailableSession(session: Execution, employeeId: Long): Mono<Execution> = lockExecution(session.id)
    .filter { it.status == ExecutionStatus.AGREED }
    .filterWhen { locked -> results.findByExecution(locked.id).hasElement().map { !it } }
    .flatMap { cancelExecution(it, "Изменилась доступность сотрудника $employeeId").thenReturn(it.copy(status = ExecutionStatus.CANCELLED)) }

  private fun details(execution: Execution) = executions.findParticipants(execution.id).collectList().map { ExecutionDetails(execution, it) }

  private fun lockExecution(id: Long) = executions.findForUpdate(id).orNotFound("Выполнение не найдено")

  private fun lockOpenWork(id: Long): Mono<Work> = works.find(id).orNotFound("Работа не найдена").flatMap { work ->
    orders.findForUpdate(work.orderId).orNotFound("Заказ не найден").flatMap { order ->
      works.findForUpdate(id).orNotFound("Работа не найдена").map { lockedWork ->
        if (order.isClosed() || lockedWork.isClosed()) {
          throw ConflictException("Для закрытой работы нельзя предложить выполнение")
        }
        lockedWork
      }
    }
  }

  private fun lockParticipants(ids: List<Long>): Mono<Void> = Flux.fromIterable(ids.sorted()).concatMap(executions::lockParticipant).then()

  private fun checkAvailability(
    ids: List<Long>,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    creatorId: Long = 0,
  ): Mono<Void> = staff.unavailable(ids, date, start, end, creatorId).flatMapMany { unavailable ->
    if (unavailable.isNotEmpty()) throw ConflictException("Сотрудник ${unavailable.first()} недоступен в указанное время")
    Flux.fromIterable(ids)
  }.concatMap { employeeId ->
    executions.hasConflict(employeeId, date, start, end).doOnNext { conflict ->
      if (conflict) throw ConflictException("У сотрудника $employeeId уже есть согласованное выполнение")
    }
  }.then()

  private fun acceptInvitation(execution: Execution, work: Work, employeeId: Long, participantIds: List<Long>): Mono<Void> {
    val id = execution.id
    return checkAvailability(participantIds, execution.date, execution.startTime, execution.endTime)
      .then(Mono.defer {
        requireFutureStart(execution.date, execution.startTime)
        executions.respond(id, employeeId, true)
      })
      .then(events.save("INVITATION_ACCEPTED", "Сотрудник $employeeId принял приглашение", work.orderId, work.id, changes = listOfNotNull(change("accepted", null, true)), extended = true))
      .then(agreeIfReady(id, work))
      .doOnSuccess { logger.info("Сотрудник id={} принял приглашение на сессию id={}", employeeId, id) }
  }

  private fun agreeIfReady(id: Long, work: Work): Mono<Void> = executions.findParticipants(id).collectList().flatMap { participants ->
    if (participants.size < work.minParticipants || participants.any { it.accepted != true }) {
      return@flatMap Mono.empty<Void>()
    }
    executions.updateStatus(id, ExecutionStatus.AGREED)
      .then(events.save("EXECUTION_AGREED", "Выполнение $id согласовано", work.orderId, work.id, changes = listOfNotNull(change("status", ExecutionStatus.PROPOSED, ExecutionStatus.AGREED)), extended = true))
      .then(notifications.execution(id, "EXECUTION_AGREED", "Сессия $id согласована"))
      .doOnSuccess { logger.info("Сессия id={} согласована, workId={}", id, work.id) }
  }

  private fun cancelExecution(execution: Execution, reason: String): Mono<Void> = works.find(execution.workId).orNotFound("Работа не найдена").flatMap { work ->
    executions.updateStatus(execution.id, ExecutionStatus.CANCELLED, reason)
      .then(events.save("EXECUTION_CANCELLED", "Выполнение ${execution.id} отменено: $reason", work.orderId, work.id, changes = listOfNotNull(change("status", execution.status, ExecutionStatus.CANCELLED)), reason = reason))
      .then(notifications.execution(execution.id, "EXECUTION_CANCELLED", reason))
      .doOnSuccess { logger.warn("Сессия id={} отменена, workId={}", execution.id, work.id) }
  }
}
