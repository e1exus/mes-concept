package ru.e1exus.history.application.port

import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import ru.e1exus.common.application.FieldChange
import ru.e1exus.history.domain.HistoryEvent

interface EventRepository {
  fun save(
    type: String,
    details: String,
    orderId: Long? = null,
    workId: Long? = null,
    changes: List<FieldChange> = emptyList(),
    reason: String? = null,
    extended: Boolean = false,
  ): Mono<Void>

  fun findByOrder(orderId: Long): Flux<HistoryEvent>
  fun find(orderId: Long?, workId: Long?, extended: Boolean): Flux<HistoryEvent>
}
