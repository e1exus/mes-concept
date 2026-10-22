package ru.e1exus.history.application.port

import ru.e1exus.history.domain.HistoryEvent

interface EventRepository {
  fun save(
    type: String,
    details: String,
    orderId: Long? = null,
    workId: Long? = null
  )

  fun findByOrder(orderId: Long): List<HistoryEvent>
}