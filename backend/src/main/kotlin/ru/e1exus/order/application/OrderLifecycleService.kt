package ru.e1exus.order.application

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderLifecycleRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.Order
import ru.e1exus.order.domain.OrderStatus
import ru.e1exus.work.application.port.WorkRepository
import org.slf4j.LoggerFactory

@Service
class OrderLifecycleService(
  private val orders: OrderRepository,
  private val works: WorkRepository,
  private val lifecycle: OrderLifecycleRepository,
  private val events: EventRepository
) {
  private val logger = LoggerFactory.getLogger(OrderLifecycleService::class.java)

  @Transactional
  fun accept(id: Long): Order {
    val order = orders.findForUpdate(id)
      ?: throw NotFoundException("Заказ не найден")

    if (order.isClosed()) {
      throw ConflictException("Закрытый заказ нельзя принять")
    }

    if (order.customerAccepted) {
      throw ConflictException("Заказчик уже подтвердил приёмку")
    }

    orders.accept(id)
    events.save("ORDER_ACCEPTED", "Заказчик подтвердил приёмку", id)
    logger.info("Заказчик подтвердил приёмку заказа id={}", id)

    return orders.find(id)!!
  }

  @Transactional
  fun complete(id: Long): Order {
    val order = orders.findForUpdate(id)
      ?: throw NotFoundException("Заказ не найден")

    if (order.status != OrderStatus.ACTIVE) {
      throw ConflictException("Завершить можно только активный заказ")
    }

    if (!order.customerAccepted) {
      throw ConflictException("Заказчик ещё не подтвердил приёмку")
    }

    if (works.findByOrder(id).isEmpty()) {
      throw ConflictException("В заказе нет производственных работ")
    }

    if (lifecycle.hasOpenWorks(id)) {
      throw ConflictException("Не все работы завершены или отменены")
    }

    orders.complete(id)
    events.save("ORDER_COMPLETED", "Заказ успешно завершён", id)
    logger.info("Заказ завершён id={}", id)

    return orders.find(id)!!
  }

  @Transactional
  fun cancel(id: Long, reason: String): Order {
    val order = orders.findForUpdate(id)
      ?: throw NotFoundException("Заказ не найден")

    if (order.isClosed()) {
      throw ConflictException("Закрытый заказ нельзя отменить")
    }

    if (reason.isBlank()) {
      throw ConflictException("Укажите причину отмены")
    }

    lifecycle.cancelOpenExecutions(id, "Заказ отменён: $reason")
    lifecycle.cancelOpenWorks(id)
    orders.cancel(id, reason)

    events.save("ORDER_CANCELLED", "Заказ отменён: $reason", id)
    logger.warn("Заказ отменён id={}", id)

    return orders.find(id)!!
  }
}