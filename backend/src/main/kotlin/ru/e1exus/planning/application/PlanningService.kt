package ru.e1exus.planning.application

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.employee.application.port.EmployeeRepository
import ru.e1exus.employee.application.port.SessionConflictPort
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.domain.ExecutionDetails
import ru.e1exus.planning.domain.ExecutionStatus
import ru.e1exus.work.application.port.WorkRepository
import java.time.LocalDate
import java.time.LocalTime
import ru.e1exus.planning.application.port.ExecutionResultRepository
import org.slf4j.LoggerFactory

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
  ): ExecutionDetails {
    val work = works.find(workId) ?: throw NotFoundException("Работа не найдена")
    val order = orders.find(work.orderId) ?: throw NotFoundException("Заказ не найден")

    if (order.isClosed() || work.isClosed()) {
      throw ConflictException("Для закрытой работы нельзя предложить выполнение")
    }

    if (end <= start) {
      throw ConflictException("Время окончания должно быть позже начала")
    }

    if (participantIds.distinct().size != participantIds.size) {
      throw ConflictException("Сотрудники не должны повторяться")
    }

    if (participantIds.size < work.minParticipants) {
      throw ConflictException("Недостаточно участников для работы")
    }

    employees.find(creatorId) ?: throw NotFoundException("Инициатор не найден")

    participantIds.sorted().forEach { employeeId ->
      employees.findForUpdate(employeeId)
        ?: throw NotFoundException("Сотрудник $employeeId не найден")

      checkAvailability(employeeId, date, start, end)
    }

    val id = executions.create(workId, creatorId, date, start, end)

    participantIds.forEach { employeeId ->
      executions.addParticipant(
        id,
        employeeId,
        if (employeeId == creatorId) true else null
      )
    }

    events.save("EXECUTION_PROPOSED", "Предложено выполнение $id", work.orderId, workId)

    logger.info(
      "Предложена сессия id={}, workId={}, участников={}",
      id,
      workId,
      participantIds.size
    )

    agreeIfReady(id)
    return get(id)
  }

  fun get(id: Long): ExecutionDetails {
    val execution = executions.find(id) ?: throw NotFoundException("Выполнение не найдено")
    return ExecutionDetails(execution, executions.findParticipants(id))
  }

  fun list(workId: Long): List<ExecutionDetails> {
    works.find(workId) ?: throw NotFoundException("Работа не найдена")
    return executions.findByWork(workId).map { get(it.id) }
  }

  @Transactional
  fun respond(id: Long, employeeId: Long, accepted: Boolean): ExecutionDetails {
    val initial = executions.find(id) ?: throw NotFoundException("Выполнение не найдено")
    val participantIds = executions.findParticipants(id).map { it.employeeId }

    participantIds.sorted().forEach { employee ->
      employees.findForUpdate(employee)
        ?: throw NotFoundException("Сотрудник не найден")
    }

    val execution = executions.findForUpdate(id)
      ?: throw NotFoundException("Выполнение не найдено")

    if (execution.status != ExecutionStatus.PROPOSED) {
      throw ConflictException("На это выполнение больше нельзя ответить")
    }

    val participant = executions.findParticipants(id).find { it.employeeId == employeeId }
      ?: throw ConflictException("Сотрудник не приглашён")

    if (participant.accepted != null) {
      throw ConflictException("Сотрудник уже ответил на приглашение")
    }

    if (!accepted) {
      executions.respond(id, employeeId, false)
      logger.info("Сотрудник id={} отказался от сессии id={}", employeeId, id)
      cancelExecution(id, "Участник отказался")
    } else {
      participantIds.forEach { employee ->
        checkAvailability(employee, execution.date, execution.startTime, execution.endTime)
      }

      executions.respond(id, employeeId, true)
      logger.info("Сотрудник id={} принял приглашение на сессию id={}", employeeId, id)

      events.save("INVITATION_ACCEPTED", "Сотрудник $employeeId принял приглашение", null, execution.workId)
      agreeIfReady(id)
    }

    return get(id)
  }

  @Transactional
  fun cancel(id: Long, reason: String): ExecutionDetails {
    val execution = executions.findForUpdate(id)
      ?: throw NotFoundException("Выполнение не найдено")

    if (execution.status == ExecutionStatus.CANCELLED) {
      throw ConflictException("Выполнение уже отменено")
    }

    if (results.findByExecution(id) != null) {
      throw ConflictException("Нельзя отменить выполнение с сохранённым отчётом")
    }

    cancelExecution(id, reason)
    return get(id)
  }

  @Transactional
  override fun cancelUnavailable(employeeId: Long) {
    val sessions = executions.findAgreedByEmployee(employeeId)

    sessions.forEach { session ->
      val available = employees.findAvailabilityByDate(employeeId, session.date).any {
        it.startTime <= session.startTime && it.endTime >= session.endTime
      }

      if (!available) {
        val locked = executions.findForUpdate(session.id)

        if (locked?.status == ExecutionStatus.AGREED) {
          cancelExecution(session.id, "Изменилась доступность сотрудника $employeeId")
        }
      }
    }
  }

  private fun checkAvailability(
    employeeId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime
  ) {
    val available = employees.findAvailabilityByDate(employeeId, date).any {
      it.startTime <= start && it.endTime >= end
    }

    if (!available) {
      throw ConflictException("Сотрудник $employeeId недоступен в указанное время")
    }

    if (executions.hasConflict(employeeId, date, start, end)) {
      throw ConflictException("У сотрудника $employeeId уже есть согласованное выполнение")
    }
  }

  private fun agreeIfReady(id: Long) {
    val execution = executions.find(id) ?: return
    val participants = executions.findParticipants(id)
    val work = works.find(execution.workId) ?: return

    if (participants.size >= work.minParticipants && participants.all { it.accepted == true }) {
      executions.updateStatus(id, ExecutionStatus.AGREED)
      events.save("EXECUTION_AGREED", "Выполнение $id согласовано", work.orderId, work.id)
      logger.info("Сессия id={} согласована, workId={}", id, work.id)
    }
  }

  private fun cancelExecution(id: Long, reason: String) {
    val execution = executions.find(id) ?: return
    executions.updateStatus(id, ExecutionStatus.CANCELLED, reason)
    val work = works.find(execution.workId) ?: return
    events.save("EXECUTION_CANCELLED", "Выполнение $id отменено: $reason", work.orderId, work.id)

    logger.warn(
      "Сессия id={} отменена, workId={}",
      id,
      work.id
    )
  }
}