package ru.e1exus.work.domain

import java.time.LocalDate

enum class WorkStatus {
  NOT_STARTED,
  IN_PROGRESS,
  COMPLETED,
  CANCELLED,
}

data class Work(
  val id: Long,
  val orderId: Long,
  val stage: String,
  val title: String,
  val description: String?,
  val deadline: LocalDate?,
  val minParticipants: Int,
  val status: WorkStatus,
) {
  fun isClosed() = status == WorkStatus.COMPLETED || status == WorkStatus.CANCELLED
}
