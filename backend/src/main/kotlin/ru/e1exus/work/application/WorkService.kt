package ru.e1exus.work.application

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderLifecycleRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.OrderStatus
import ru.e1exus.work.application.port.WorkRepository
import ru.e1exus.work.domain.Work
import ru.e1exus.work.domain.WorkStatus
import java.time.LocalDate

@Service
class WorkService(
  private val works: WorkRepository,
  private val orders: OrderRepository,
  private val events: EventRepository,
  private val lifecycle: OrderLifecycleRepository
) {
  private val logger = LoggerFactory.getLogger(WorkService::class.java)

  @Transactional
  fun create(orderId: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int): Mono<Work> =
    lockOrder(orderId).flatMap { order ->
      if (order.isClosed()) throw ConflictException("Нельзя добавить работу в закрытый заказ")

      works.create(orderId, stage, title, description, deadline, minParticipants).flatMap { id ->
        val startOrder = if (order.status == OrderStatus.REGISTERED) {
          orders.updateStatus(orderId, OrderStatus.NOT_STARTED)
        } else Mono.empty<Void>()

        startOrder.then(events.save("WORK_CREATED", "Создана работа: $title", orderId, id)).then(get(id))
      }
    }.doOnNext { logger.info("Создана работа id={}, orderId={}", it.id, orderId) }

  fun get(id: Long) = works.find(id).orNotFound("Работа не найдена")

  fun list(orderId: Long) =
    orders.find(orderId).orNotFound("Заказ не найден").thenMany(works.findByOrder(orderId))

  @Transactional
  fun update(id: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int): Mono<Work> =
    lockOpenWork(id, "Закрытую работу или работу закрытого заказа нельзя изменять").flatMap { work ->
      works.update(id, stage, title, description, deadline, minParticipants)
        .then(events.save("WORK_UPDATED", "Изменена работа: $title", work.orderId, id))
        .then(get(id))
        .doOnNext { logger.info("Изменена работа id={}, orderId={}", id, work.orderId) }
    }

  @Transactional
  fun cancel(id: Long, reason: String): Mono<Work> =
    lockOpenWork(id, "Эту работу нельзя отменить").flatMap { work ->
      if (reason.isBlank()) throw ConflictException("Укажите причину отмены")

      lifecycle.cancelExecutionsForWork(id, "Работа отменена: $reason")
        .then(works.updateStatus(id, WorkStatus.CANCELLED))
        .then(events.save("WORK_CANCELLED", "Работа отменена. Причина: $reason", work.orderId, id))
        .then(get(id))
        .doOnNext { logger.warn("Отменена работа id={}, orderId={}", id, work.orderId) }
    }

  private fun lockOrder(id: Long) = orders.findForUpdate(id).orNotFound("Заказ не найден")

  private fun lockOpenWork(id: Long, message: String): Mono<Work> =
    get(id).flatMap { work ->
      lockOrder(work.orderId).flatMap { order ->
        works.findForUpdate(id).orNotFound("Работа не найдена").map { lockedWork ->
          if (order.isClosed() || lockedWork.isClosed()) throw ConflictException(message)
          lockedWork
        }
      }
    }
}
