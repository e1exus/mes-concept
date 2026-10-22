package ru.e1exus.planning.application

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.OrderStatus
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.application.port.ExecutionResultRepository
import ru.e1exus.planning.domain.ExecutionResult
import ru.e1exus.planning.domain.ExecutionStatus
import ru.e1exus.planning.domain.ResultType
import ru.e1exus.work.application.port.WorkRepository
import ru.e1exus.work.domain.WorkStatus
import org.slf4j.LoggerFactory

@Service
class ExecutionResultService(
  private val results: ExecutionResultRepository,
  private val executions: ExecutionRepository,
  private val works: WorkRepository,
  private val orders: OrderRepository,
  private val events: EventRepository
) {
  private val logger = LoggerFactory.getLogger(ExecutionResultService::class.java)

  fun get(executionId: Long): ExecutionResult {
    executions.find(executionId)
      ?: throw NotFoundException("Выполнение не найдено")

    return results.findByExecution(executionId)
      ?: throw NotFoundException("Отчёт не найден")
  }

  @Transactional
  fun submit(
    executionId: Long,
    employeeId: Long,
    type: ResultType,
    report: String?,
    reason: String?
  ): ExecutionResult {
    val initialExecution = executions.find(executionId)
      ?: throw NotFoundException("Выполнение не найдено")

    val initialWork = works.find(initialExecution.workId)
      ?: throw NotFoundException("Работа не найдена")

    val order = orders.findForUpdate(initialWork.orderId)
      ?: throw NotFoundException("Заказ не найден")

    val work = works.findForUpdate(initialWork.id)
      ?: throw NotFoundException("Работа не найдена")

    val execution = executions.findForUpdate(executionId)
      ?: throw NotFoundException("Выполнение не найдено")

    if (order.isClosed() || work.isClosed()) {
      throw ConflictException("Работа или заказ уже закрыты")
    }

    if (execution.status != ExecutionStatus.AGREED) {
      throw ConflictException("Отчёт возможен только по согласованному выполнению")
    }

    val isParticipant = executions.findParticipants(executionId).any {
      it.employeeId == employeeId && it.accepted == true
    }

    if (!isParticipant) {
      throw ConflictException("Отчёт может отправить только согласованный участник")
    }

    if (results.findByExecution(executionId) != null) {
      throw ConflictException("По этому выполнению уже есть отчёт")
    }

    if (type == ResultType.WORKED && report.isNullOrBlank()) {
      throw ConflictException("Для результата WORKED нужен отчёт")
    }

    results.create(executionId, employeeId, type, report, reason)

    when (type) {
      ResultType.NOT_STARTED -> Unit

      ResultType.WORKED -> {
        if (work.status == WorkStatus.NOT_STARTED) {
          works.updateStatus(work.id, WorkStatus.IN_PROGRESS)
        }
      }

      ResultType.COMPLETED -> {
        works.updateStatus(work.id, WorkStatus.COMPLETED)
        logger.info("Работа id={} завершена", work.id)
      }
    }

    if (type == ResultType.WORKED || type == ResultType.COMPLETED) {
      if (order.status == OrderStatus.REGISTERED ||
        order.status == OrderStatus.NOT_STARTED) {
        orders.updateStatus(order.id, OrderStatus.ACTIVE)
        logger.info("Заказ id={} переведён в ACTIVE", order.id)
      }
    }

    events.save(
      "EXECUTION_RESULT",
      "Выполнение $executionId: ${type.name}. Сотрудник: $employeeId. Отчёт: ${report ?: ""}. Причина: ${reason ?: ""}",
      order.id,
      work.id
    )

    logger.info(
      "Сохранён результат выполнения executionId={}, workId={}, employeeId={}, result={}",
      executionId,
      work.id,
      employeeId,
      type
    )

    return get(executionId)
  }
}