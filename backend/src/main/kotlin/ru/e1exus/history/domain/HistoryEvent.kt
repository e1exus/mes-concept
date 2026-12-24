package ru.e1exus.history.domain

import ru.e1exus.common.application.FieldChange
import java.time.OffsetDateTime

data class HistoryEvent(
  val id: Long,
  val eventType: String,
  val orderId: Long?,
  val workId: Long?,
  val actorId: Long?,
  val details: String,
  val createdAt: OffsetDateTime,
  val changes: List<FieldChange> = emptyList(),
  val reason: String? = null,
)
