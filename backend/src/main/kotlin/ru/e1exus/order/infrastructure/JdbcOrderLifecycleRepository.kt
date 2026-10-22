package ru.e1exus.order.infrastructure

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import ru.e1exus.order.application.port.OrderLifecycleRepository

@Repository
class JdbcOrderLifecycleRepository(
  private val jdbc: JdbcTemplate
) : OrderLifecycleRepository {

  override fun hasOpenWorks(orderId: Long): Boolean =
    jdbc.queryForObject(
      """
        SELECT EXISTS (
          SELECT 1 FROM works
          WHERE order_id = ?
          AND status NOT IN ('COMPLETED', 'CANCELLED')
        )
      """.trimIndent(),
      Boolean::class.java,
      orderId
    ) ?: false

  override fun cancelOpenWorks(orderId: Long) {
    jdbc.update(
      """
        UPDATE works SET status = 'CANCELLED'
        WHERE order_id = ?
        AND status NOT IN ('COMPLETED', 'CANCELLED')
      """.trimIndent(),
      orderId
    )
  }

  override fun cancelOpenExecutions(orderId: Long, reason: String) {
    jdbc.update(
      """
        UPDATE executions
        SET status = 'CANCELLED', cancel_reason = ?
        WHERE status IN ('PROPOSED', 'AGREED')
        AND work_id IN (
          SELECT id FROM works WHERE order_id = ?
        )
      """.trimIndent(),
      reason, orderId
    )
  }

  override fun cancelExecutionsForWork(workId: Long, reason: String) {
    jdbc.update(
      """
        UPDATE executions
        SET status = 'CANCELLED', cancel_reason = ?
        WHERE work_id = ?
        AND status IN ('PROPOSED', 'AGREED')
      """.trimIndent(),
      reason, workId
    )
  }
}