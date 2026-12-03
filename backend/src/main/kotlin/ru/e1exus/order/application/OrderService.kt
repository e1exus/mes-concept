package ru.e1exus.order.application

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.Order
import java.time.LocalDate

@Service
class OrderService(
  private val orders: OrderRepository,
  private val events: EventRepository
) {
  private val logger = LoggerFactory.getLogger(OrderService::class.java)

  @Transactional
  fun create(source: String, model: String, configuration: String, description: String?, deadline: LocalDate): Mono<Order> =
    orders.create(source, model, configuration, description, deadline).flatMap { id ->
      events.save("ORDER_CREATED", "Создан заказ", id).then(get(id))
    }.doOnNext { logger.info("Создан заказ id={}", it.id) }

  fun get(id: Long) = orders.find(id).orNotFound("Заказ не найден")

  fun list() = orders.findAll()

  @Transactional
  fun update(id: Long, configuration: String, description: String?, deadline: LocalDate, reason: String?): Mono<Order> =
    orders.findForUpdate(id).orNotFound("Заказ не найден").flatMap { order ->
      if (order.isClosed()) throw ConflictException("Закрытый заказ нельзя изменять")
      val deadlineChanged = order.deadline != deadline
      if (deadlineChanged && reason.isNullOrBlank()) {
        throw ConflictException("Для изменения срока укажите причину")
      }

      orders.update(id, configuration, description, deadline)
        .then(events.save("ORDER_UPDATED", "Изменён заказ. Причина изменения срока: ${reason ?: "не менялся"}", id))
        .then(get(id))
        .doOnNext { logger.info("Изменён заказ id={}, срокИзменён={}", id, deadlineChanged) }
    }
}
