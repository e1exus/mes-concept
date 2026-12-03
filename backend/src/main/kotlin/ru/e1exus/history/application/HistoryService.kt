package ru.e1exus.history.application

import org.springframework.stereotype.Service
import ru.e1exus.common.application.orNotFound
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository

@Service
class HistoryService(
  private val orders: OrderRepository,
  private val events: EventRepository
) {
  fun getOrderHistory(orderId: Long) =
    orders.find(orderId).orNotFound("Заказ не найден").thenMany(events.findByOrder(orderId))
}
