package ru.e1exus.planning.application

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.employee.application.port.EmployeeRepository
import ru.e1exus.employee.application.port.SessionConflictPort
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.application.port.ExecutionResultRepository
import ru.e1exus.planning.domain.Execution
import ru.e1exus.planning.domain.ExecutionDetails
import ru.e1exus.planning.domain.ExecutionStatus
import ru.e1exus.work.application.port.WorkRepository
import ru.e1exus.work.domain.Work
import java.time.LocalDate
import java.time.LocalTime

@Service
class PlanningService(
  private val executions: ExecutionRepository,
  private val employees: EmployeeRepository,
  private val works: WorkRepository,
  private val orders: OrderRepository,
  private val events: EventRepository,
  private val results: ExecutionResultRepository
) : SessionConflictPort {
  private val logger = LoggerFactory.getLogger(PlanningService::class.java)

  @Transactional
  fun propose(
    workId: Long,
    creatorId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    participantIds: List<Long>
  ): Mono<ExecutionDetails> =
    lockOpenWork(workId).flatMap { work ->
      if (end <= start) throw ConflictException("Время окончания должно быть позже начала")
      if (participantIds.distinct().size != participantIds.size) throw ConflictException("Сотрудники не должны повторяться")
      if (participantIds.size < work.minParticipants) throw ConflictException("Недостаточно участников для работы")

      val checkParticipants = Flux.fromIterable(participantIds.sorted()).concatMap { employeeId ->
        employees.findForUpdate(employeeId).orNotFound("Сотрудник $employeeId не найден")
          .then(checkAvailability(employeeId, date, start, end))
      }.then()

      employees.find(creatorId).orNotFound("Инициатор не найден")
        .then(checkParticipants)
        .then(executions.create(workId, creatorId, date, start, end))
        .flatMap { id ->
          Flux.fromIterable(participantIds).concatMap { employeeId ->
            executions.addParticipant(id, employeeId, true.takeIf { employeeId == creatorId })
          }.then(events.save("EXECUTION_PROPOSED", "Предложено выполнение $id", work.orderId, workId))
            .then(agreeIfReady(id, work))
            .then(get(id))
        }
    }.doOnNext { logger.info("Предложена сессия id={}, workId={}, участников={}", it.execution.id, workId, participantIds.size) }

  fun get(id: Long) = executions.find(id).orNotFound("Выполнение не найдено").flatMap(::details)

  fun list(workId: Long) =
    works.find(workId).orNotFound("Работа не найдена")
      .then(executions.findByWork(workId).collectList())
      .flatMapMany { Flux.fromIterable(it).concatMap(::details) }

  @Transactional
  fun respond(id: Long, employeeId: Long, accepted: Boolean): Mono<ExecutionDetails> =
    executions.find(id).orNotFound("Выполнение не найдено").then(executions.findParticipants(id).collectList())
      .flatMap { participants ->
        Flux.fromIterable(participants).concatMap {
          employees.findForUpdate(it.employeeId).orNotFound("Сотрудник не найден")
        }.then(lockExecution(id))
      }.flatMap { execution ->
        if (execution.status != ExecutionStatus.PROPOSED) {
          throw ConflictException("На это выполнение больше нельзя ответить")
        }

        executions.findParticipants(id).collectList().flatMap { participants ->
          val participant = participants.find { it.employeeId == employeeId }
            ?: throw ConflictException("Сотрудник не приглашён")
          if (participant.accepted != null) throw ConflictException("Сотрудник уже ответил на приглашение")

          if (accepted) {
            acceptInvitation(execution, employeeId, participants.map { it.employeeId })
          } else {
            executions.respond(id, employeeId, false).then(cancelExecution(execution, "Участник отказался"))
          }
        }
      }.then(get(id))

  @Transactional
  fun cancel(id: Long, reason: String): Mono<ExecutionDetails> =
    lockExecution(id).flatMap { execution ->
      if (execution.status == ExecutionStatus.CANCELLED) throw ConflictException("Выполнение уже отменено")
      results.findByExecution(id).hasElement().flatMap { hasResult ->
        if (hasResult) throw ConflictException("Нельзя отменить выполнение с сохранённым отчётом")
        cancelExecution(execution, reason)
      }
    }.then(get(id))

  @Transactional
  override fun cancelUnavailable(employeeId: Long): Mono<Void> =
    executions.findAgreedByEmployee(employeeId).collectList().flatMap { sessions ->
      Flux.fromIterable(sessions).concatMap { session ->
        available(employeeId, session.date, session.startTime, session.endTime).flatMap { isAvailable ->
          if (isAvailable) return@flatMap Mono.empty<Void>()

          lockExecution(session.id).flatMap { locked ->
            if (locked.status == ExecutionStatus.AGREED) {
              cancelExecution(locked, "Изменилась доступность сотрудника $employeeId")
            } else Mono.empty<Void>()
          }
        }
      }.then()
    }

  private fun details(execution: Execution) =
    executions.findParticipants(execution.id).collectList().map { ExecutionDetails(execution, it) }

  private fun lockExecution(id: Long) = executions.findForUpdate(id).orNotFound("Выполнение не найдено")

  private fun lockOpenWork(id: Long): Mono<Work> =
    works.find(id).orNotFound("Работа не найдена").flatMap { work ->
      orders.findForUpdate(work.orderId).orNotFound("Заказ не найден").flatMap { order ->
        works.findForUpdate(id).orNotFound("Работа не найдена").map { lockedWork ->
          if (order.isClosed() || lockedWork.isClosed()) {
            throw ConflictException("Для закрытой работы нельзя предложить выполнение")
          }
          lockedWork
        }
      }
    }

  private fun available(employeeId: Long, date: LocalDate, start: LocalTime, end: LocalTime) =
    employees.findAvailabilityByDate(employeeId, date).collectList()
      .map { intervals -> intervals.any { it.startTime <= start && it.endTime >= end } }

  private fun checkAvailability(employeeId: Long, date: LocalDate, start: LocalTime, end: LocalTime): Mono<Void> =
    available(employeeId, date, start, end).flatMap { isAvailable ->
      if (!isAvailable) throw ConflictException("Сотрудник $employeeId недоступен в указанное время")
      executions.hasConflict(employeeId, date, start, end)
    }.doOnNext { conflict ->
      if (conflict) throw ConflictException("У сотрудника $employeeId уже есть согласованное выполнение")
    }.then()

  private fun acceptInvitation(execution: Execution, employeeId: Long, participantIds: List<Long>): Mono<Void> {
    val id = execution.id
    return Flux.fromIterable(participantIds).concatMap {
      checkAvailability(it, execution.date, execution.startTime, execution.endTime)
    }.then(executions.respond(id, employeeId, true))
      .then(events.save("INVITATION_ACCEPTED", "Сотрудник $employeeId принял приглашение", null, execution.workId))
      .then(works.find(execution.workId).orNotFound("Работа не найдена"))
      .flatMap { agreeIfReady(id, it) }
      .doOnSuccess { logger.info("Сотрудник id={} принял приглашение на сессию id={}", employeeId, id) }
  }

  private fun agreeIfReady(id: Long, work: Work): Mono<Void> =
    executions.findParticipants(id).collectList().flatMap { participants ->
      if (participants.size < work.minParticipants || participants.any { it.accepted != true }) {
        return@flatMap Mono.empty<Void>()
      }
      executions.updateStatus(id, ExecutionStatus.AGREED)
        .then(events.save("EXECUTION_AGREED", "Выполнение $id согласовано", work.orderId, work.id))
        .doOnSuccess { logger.info("Сессия id={} согласована, workId={}", id, work.id) }
    }

  private fun cancelExecution(execution: Execution, reason: String): Mono<Void> =
    works.find(execution.workId).orNotFound("Работа не найдена").flatMap { work ->
      executions.updateStatus(execution.id, ExecutionStatus.CANCELLED, reason)
        .then(events.save("EXECUTION_CANCELLED", "Выполнение ${execution.id} отменено: $reason", work.orderId, work.id))
        .doOnSuccess { logger.warn("Сессия id={} отменена, workId={}", execution.id, work.id) }
    }
}
