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
  val feedback: String? = null,
  val configurationFilename: String? = null,
  val readyForHandover: Boolean = false,
) {
  val suggestPlanning get() = status == OrderStatus.REGISTERED
  val suggestHandover get() = readyForHandover && status == OrderStatus.ACTIVE
  val suggestFeedback get() = status == OrderStatus.COMPLETED && feedback.isNullOrBlank()

  fun isClosed() = status == OrderStatus.COMPLETED || status == OrderStatus.CANCELLED
}

data class ConfigurationDocument(val filename: String, val content: ByteArray)
