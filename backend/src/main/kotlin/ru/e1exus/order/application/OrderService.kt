package ru.e1exus.order.application

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.Order
import java.time.LocalDate
import org.slf4j.LoggerFactory

@Service
class OrderService(
  private val orders: OrderRepository,
  private val events: EventRepository
) {
  private val logger = LoggerFactory.getLogger(OrderService::class.java)

  @Transactional
  fun create(
    source: String,
    model: String,
    configuration: String,
    description: String?,
    deadline: LocalDate
  ): Order {
    val id = orders.create(source, model, configuration, description, deadline)

    events.save("ORDER_CREATED", "Создан заказ", id)

    logger.info("Создан заказ id={}", id)

    return get(id)
  }

  fun get(id: Long): Order =
    orders.find(id) ?: throw NotFoundException("Заказ не найден")

  fun list(): List<Order> = orders.findAll()

  @Transactional
  fun update(
    id: Long,
    configuration: String,
    description: String?,
    deadline: LocalDate,
    reason: String?
  ): Order {
    val order = orders.findForUpdate(id)
      ?: throw NotFoundException("Заказ не найден")

    if (order.isClosed()) {
      throw ConflictException("Закрытый заказ нельзя изменять")
    }

    if (order.deadline != deadline && reason.isNullOrBlank()) {
      throw ConflictException("Для изменения срока укажите причину")
    }

    orders.update(id, configuration, description, deadline)

    events.save(
      "ORDER_UPDATED",
      "Изменён заказ. Причина изменения срока: ${reason ?: "не менялся"}",
      id
    )

    logger.info(
      "Изменён заказ id={}, срокИзменён={}",
      id,
      order.deadline != deadline
    )

    return get(id)
  }
}