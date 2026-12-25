package ru.e1exus.history.application

import org.springframework.stereotype.Service
import reactor.core.publisher.Mono
import ru.e1exus.common.application.orNotFound
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.work.application.port.WorkRepository

@Service
class HistoryService(
  private val orders: OrderRepository,
  private val works: WorkRepository,
  private val events: EventRepository,
) {
  fun getOrderHistory(orderId: Long) = orders.find(orderId).orNotFound("Заказ не найден").thenMany(events.findByOrder(orderId))

  fun find(orderId: Long?, workId: Long?, extended: Boolean) = when {
    orderId != null -> orders.find(orderId).orNotFound("Заказ не найден").then()
    workId != null -> works.find(workId).orNotFound("Работа не найдена").then()
    else -> Mono.empty<Void>()
  }.thenMany(events.find(orderId, workId, extended))
}
