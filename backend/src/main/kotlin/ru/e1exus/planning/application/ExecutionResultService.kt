package ru.e1exus.planning.application

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.Order
import ru.e1exus.order.domain.OrderStatus
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.application.port.ExecutionResultRepository
import ru.e1exus.planning.domain.Execution
import ru.e1exus.planning.domain.ExecutionResult
import ru.e1exus.planning.domain.ExecutionStatus
import ru.e1exus.planning.domain.ResultType
import ru.e1exus.work.application.port.WorkRepository
import ru.e1exus.work.domain.Work
import ru.e1exus.work.domain.WorkStatus

@Service
class ExecutionResultService(
  private val results: ExecutionResultRepository,
  private val executions: ExecutionRepository,
  private val works: WorkRepository,
  private val orders: OrderRepository,
  private val events: EventRepository,
) {
  private val logger = LoggerFactory.getLogger(ExecutionResultService::class.java)

  fun get(executionId: Long) = executions.find(executionId).orNotFound("Выполнение не найдено")
    .then(results.findByExecution(executionId).orNotFound("Отчёт не найден"))

  @Transactional
  fun submit(executionId: Long, employeeId: Long, type: ResultType, report: String?, reason: String?): Mono<ExecutionResult> = executions.find(executionId).orNotFound("Выполнение не найдено")
    .flatMap { works.find(it.workId).orNotFound("Работа не найдена") }
    .flatMap { initialWork ->
      orders.findForUpdate(initialWork.orderId).orNotFound("Заказ не найден").flatMap { order ->
        works.findForUpdate(initialWork.id).orNotFound("Работа не найдена").flatMap { work ->
          executions.findForUpdate(executionId).orNotFound("Выполнение не найдено").flatMap { execution ->
            checkSubmission(order, work, execution, employeeId, type, report)
              .then(results.create(executionId, employeeId, type, report, reason))
              .then(updateStatuses(order, work, type))
              .then(
                events.save(
                  "EXECUTION_RESULT",
                  "Выполнение $executionId: ${type.name}. Сотрудник: $employeeId. Отчёт: ${report ?: ""}. Причина: ${reason ?: ""}",
                  order.id,
                  work.id,
                ),
              )
              .then(results.findByExecution(executionId).orNotFound("Отчёт не найден"))
          }
        }
      }
    }.doOnNext {
      logger.info("Сохранён результат выполнения executionId={}, employeeId={}, result={}", executionId, employeeId, type)
    }

  private fun checkSubmission(
    order: Order,
    work: Work,
    execution: Execution,
    employeeId: Long,
    type: ResultType,
    report: String?,
  ): Mono<Void> {
    if (order.isClosed() || work.isClosed()) throw ConflictException("Работа или заказ уже закрыты")
    if (execution.status != ExecutionStatus.AGREED) {
      throw ConflictException("Отчёт возможен только по согласованному выполнению")
    }

    return executions.findParticipants(execution.id).collectList().flatMap { participants ->
      if (participants.none { it.employeeId == employeeId && it.accepted == true }) {
        throw ConflictException("Отчёт может отправить только согласованный участник")
      }
      results.findByExecution(execution.id).hasElement()
    }.doOnNext { hasResult ->
      if (hasResult) throw ConflictException("По этому выполнению уже есть отчёт")
      if (type == ResultType.WORKED && report.isNullOrBlank()) {
        throw ConflictException("Для результата WORKED нужен отчёт")
      }
    }.then()
  }

  private fun updateStatuses(order: Order, work: Work, type: ResultType): Mono<Void> {
    val updateWork = when {
      type == ResultType.COMPLETED -> works.updateStatus(work.id, WorkStatus.COMPLETED)
      type == ResultType.WORKED && work.status == WorkStatus.NOT_STARTED -> works.updateStatus(work.id, WorkStatus.IN_PROGRESS)
      else -> Mono.empty<Void>()
    }

    return if (type != ResultType.NOT_STARTED && order.status in listOf(OrderStatus.REGISTERED, OrderStatus.NOT_STARTED)) {
      updateWork.then(orders.updateStatus(order.id, OrderStatus.ACTIVE))
    } else {
      updateWork
    }
  }
}
