package ru.e1exus.order.application.port

interface OrderLifecycleRepository {
  fun hasOpenWorks(orderId: Long): Boolean
  fun cancelOpenWorks(orderId: Long)
  fun cancelOpenExecutions(orderId: Long, reason: String)
  fun cancelExecutionsForWork(workId: Long, reason: String)
}