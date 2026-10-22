package ru.e1exus.order.application.port

import ru.e1exus.order.domain.Order
import ru.e1exus.order.domain.OrderStatus
import java.time.LocalDate

interface OrderRepository {
  fun create(source: String, model: String, configuration: String, description: String?, deadline: LocalDate): Long
  fun find(id: Long): Order?
  fun findForUpdate(id: Long): Order?
  fun findAll(): List<Order>
  fun update(id: Long, configuration: String, description: String?, deadline: LocalDate)
  fun updateStatus(id: Long, status: OrderStatus)
  fun accept(id: Long)
  fun complete(id: Long)
  fun cancel(id: Long, reason: String)
}