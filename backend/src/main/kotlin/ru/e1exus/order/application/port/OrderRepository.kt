package ru.e1exus.order.application.port

import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import ru.e1exus.order.domain.ConfigurationDocument
import ru.e1exus.order.domain.Order
import ru.e1exus.order.domain.OrderStatus
import java.time.LocalDate

interface OrderRepository {
  fun create(source: String, model: String, configuration: String, description: String?, deadline: LocalDate): Mono<Long>
  fun find(id: Long): Mono<Order>
  fun findForUpdate(id: Long): Mono<Order>
  fun findAll(archived: Boolean? = null): Flux<Order>
  fun update(id: Long, configuration: String, description: String?, deadline: LocalDate): Mono<Void>
  fun saveDocument(id: Long, document: ConfigurationDocument?): Mono<Void>
  fun findDocument(id: Long): Mono<ConfigurationDocument>
  fun saveFeedback(id: Long, feedback: String?): Mono<Void>
  fun updateStatus(id: Long, status: OrderStatus): Mono<Void>
  fun accept(id: Long): Mono<Void>
  fun complete(id: Long): Mono<Void>
  fun cancel(id: Long, reason: String): Mono<Void>
}
