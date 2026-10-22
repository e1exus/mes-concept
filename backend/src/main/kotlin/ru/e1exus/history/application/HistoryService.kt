package ru.e1exus.history.application

import org.springframework.stereotype.Service
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.history.domain.HistoryEvent
import ru.e1exus.order.application.port.OrderRepository

@Service
class HistoryService(
  private val orders: OrderRepository,
  private val events: EventRepository
) {

  fun getOrderHistory(orderId: Long): List<HistoryEvent> {
    orders.find(orderId) ?: throw NotFoundException("Заказ не найден")
    return events.findByOrder(orderId)
  }
}