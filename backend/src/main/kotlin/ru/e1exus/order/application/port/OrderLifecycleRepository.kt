package ru.e1exus.order.application.port

import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import ru.e1exus.common.application.FieldChange

data class Cancellation(val id: Long, val previousStatus: String) {
  val statusChange get() = FieldChange("status", previousStatus, "CANCELLED")
}

interface OrderLifecycleRepository {
  fun hasOpenWorks(orderId: Long): Mono<Boolean>
  fun cancelOpenWorks(orderId: Long): Flux<Cancellation>
  fun cancelOpenExecutions(orderId: Long, reason: String): Flux<Cancellation>
  fun cancelExecutionsForWork(workId: Long, reason: String): Flux<Cancellation>
}
