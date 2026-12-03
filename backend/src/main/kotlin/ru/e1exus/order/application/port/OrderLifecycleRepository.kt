package ru.e1exus.order.application.port

import reactor.core.publisher.Mono

interface OrderLifecycleRepository {
  fun hasOpenWorks(orderId: Long): Mono<Boolean>
  fun cancelOpenWorks(orderId: Long): Mono<Void>
  fun cancelOpenExecutions(orderId: Long, reason: String): Mono<Void>
  fun cancelExecutionsForWork(workId: Long, reason: String): Mono<Void>
}
