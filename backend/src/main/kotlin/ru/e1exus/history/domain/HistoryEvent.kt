package ru.e1exus.history.domain

import java.time.OffsetDateTime

data class HistoryEvent(
  val id: Long,
  val eventType: String,
  val orderId: Long?,
  val workId: Long?,
  val actorId: Long?,
  val details: String,
  val createdAt: OffsetDateTime,
)
