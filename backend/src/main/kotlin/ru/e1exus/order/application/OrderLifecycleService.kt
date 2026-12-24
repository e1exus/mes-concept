package ru.e1exus.order.application

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.common.application.change
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.notification.Notifications
import ru.e1exus.order.application.port.OrderLifecycleRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.Order
import ru.e1exus.order.domain.OrderStatus
import ru.e1exus.work.application.port.WorkRepository

@Service
class OrderLifecycleService(
  private val orders: OrderRepository,
  private val works: WorkRepository,
  private val lifecycle: OrderLifecycleRepository,
  private val events: EventRepository,
  private val notifications: Notifications,
) {
  private val logger = LoggerFactory.getLogger(OrderLifecycleService::class.java)

  @Transactional
  fun accept(id: Long): Mono<Order> = lockOrder(id).flatMap { order ->
    if (order.isClosed()) throw ConflictException("Закрытый заказ нельзя принять")
    if (order.customerAccepted) throw ConflictException("Заказчик уже подтвердил приёмку")
    if (order.status != OrderStatus.ACTIVE) throw ConflictException("Подтвердить приёмку можно только для активного заказа")

    lifecycle.hasOpenWorks(id).flatMap { hasOpenWorks ->
      if (hasOpenWorks) throw ConflictException("Не все работы завершены или отменены")
      orders.accept(id)
    }
      .then(events.save("ORDER_ACCEPTED", "Заказчик подтвердил приёмку", id, changes = listOfNotNull(change("customerAccepted", false, true))))
      .then(getOrder(id))
      .doOnNext { logger.info("Заказчик подтвердил приёмку заказа id={}", id) }
  }

  @Transactional
  fun complete(id: Long): Mono<Order> = lockOrder(id).flatMap { order ->
    if (order.status != OrderStatus.ACTIVE) throw ConflictException("Завершить можно только активный заказ")
    if (!order.customerAccepted) throw ConflictException("Заказчик ещё не подтвердил приёмку")

    works.findByOrder(id).collectList().flatMap { orderWorks ->
      if (orderWorks.isEmpty()) throw ConflictException("В заказе нет производственных работ")
      lifecycle.hasOpenWorks(id)
    }.flatMap { hasOpenWorks ->
      if (hasOpenWorks) throw ConflictException("Не все работы завершены или отменены")
      orders.complete(id)
        .then(events.save("ORDER_COMPLETED", "Заказ успешно завершён", id, changes = listOfNotNull(change("status", order.status, OrderStatus.COMPLETED))))
        .then(notifications.feedback(id))
        .then(getOrder(id))
        .doOnNext { logger.info("Заказ завершён id={}", id) }
    }
  }

  @Transactional
  fun cancel(id: Long, reason: String): Mono<Order> = lockOrder(id).flatMap { order ->
    if (order.isClosed()) throw ConflictException("Закрытый заказ нельзя отменить")
    if (reason.isBlank()) throw ConflictException("Укажите причину отмены")

    lifecycle.cancelOpenExecutions(id, "Заказ отменён: $reason").collectList()
      .flatMap { sessions -> reactor.core.publisher.Flux.fromIterable(sessions).concatMap { notifications.cancelled(it, "Заказ отменён: $reason") }.then() }
      .then(lifecycle.cancelOpenWorks(id).collectList()).flatMap { cancelled ->
        reactor.core.publisher.Flux.fromIterable(cancelled).concatMap {
          events.save("WORK_CANCELLED", "Работа отменена вместе с заказом", id, it.id, changes = listOf(it.statusChange), reason = reason)
        }.then()
      }
      .then(orders.cancel(id, reason))
      .then(events.save("ORDER_CANCELLED", "Заказ отменён: $reason", id, changes = listOfNotNull(change("status", order.status, OrderStatus.CANCELLED)), reason = reason))
      .then(getOrder(id))
      .doOnNext { logger.warn("Заказ отменён id={}", id) }
  }

  private fun lockOrder(id: Long) = orders.findForUpdate(id).orNotFound("Заказ не найден")

  private fun getOrder(id: Long) = orders.find(id).orNotFound("Заказ не найден")
}
