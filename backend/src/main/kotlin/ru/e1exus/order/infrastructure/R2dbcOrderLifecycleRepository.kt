package ru.e1exus.order.infrastructure

import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.column
import ru.e1exus.order.application.port.OrderLifecycleRepository

@Repository
class R2dbcOrderLifecycleRepository(private val db: DatabaseClient) : OrderLifecycleRepository {
  override fun hasOpenWorks(orderId: Long) = db.sql(
    """
      SELECT EXISTS (
        SELECT 1 FROM works WHERE order_id = :orderId AND status NOT IN ('COMPLETED', 'CANCELLED')
      ) AS has_open_works
    """.trimIndent(),
  ).bind("orderId", orderId).map { it.column<Boolean>("has_open_works") }.one()

  override fun cancelOpenWorks(orderId: Long) = db.sql(
    """
      UPDATE works SET status = 'CANCELLED'
      WHERE order_id = :orderId AND status NOT IN ('COMPLETED', 'CANCELLED')
    """.trimIndent(),
  ).bind("orderId", orderId).then()

  override fun cancelOpenExecutions(orderId: Long, reason: String) = db.sql(
    """
      UPDATE executions e SET status = 'CANCELLED', cancel_reason = :reason
      WHERE status IN ('PROPOSED', 'AGREED')
      AND work_id IN (SELECT id FROM works WHERE order_id = :orderId)
      AND e.date + e.start_time > LOCALTIMESTAMP
      AND NOT EXISTS (SELECT 1 FROM execution_results r WHERE r.execution_id = e.id)
    """.trimIndent(),
  ).bind("reason", reason).bind("orderId", orderId).then()

  override fun cancelExecutionsForWork(workId: Long, reason: String) = db.sql(
    """
      UPDATE executions e SET status = 'CANCELLED', cancel_reason = :reason
      WHERE work_id = :workId AND status IN ('PROPOSED', 'AGREED')
      AND e.date + e.start_time > LOCALTIMESTAMP
      AND NOT EXISTS (SELECT 1 FROM execution_results r WHERE r.execution_id = e.id)
    """.trimIndent(),
  ).bind("reason", reason).bind("workId", workId).then()
}
