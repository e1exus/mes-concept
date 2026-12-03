package ru.e1exus.order.domain

import java.time.LocalDate

enum class OrderStatus {
  REGISTERED,
  NOT_STARTED,
  ACTIVE,
  COMPLETED,
  CANCELLED,
}

data class Order(
  val id: Long,
  val source: String,
  val boatModel: String,
  val configuration: String,
  val description: String?,
  val deadline: LocalDate,
  val status: OrderStatus,
  val customerAccepted: Boolean,
  val cancelReason: String?,
) {
  fun isClosed() = status == OrderStatus.COMPLETED || status == OrderStatus.CANCELLED
}
