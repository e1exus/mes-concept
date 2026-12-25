package ru.e1exus.order.infrastructure

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.column
import ru.e1exus.order.application.port.Cancellation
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
      WITH previous AS (
        SELECT id, status FROM works
        WHERE order_id = :orderId AND status NOT IN ('COMPLETED', 'CANCELLED') FOR UPDATE
      )
      UPDATE works w SET status = 'CANCELLED' FROM previous WHERE w.id = previous.id
      RETURNING w.id, previous.status AS previous_status
    """.trimIndent(),
  ).bind("orderId", orderId).map(::cancellation).all()

  override fun cancelOpenExecutions(orderId: Long, reason: String) = db.sql(
    cancelExecutions("e.work_id IN (SELECT id FROM works WHERE order_id = :orderId)"),
  ).bind("now", java.time.LocalDateTime.now()).bind("reason", reason).bind("orderId", orderId).map(::cancellation).all()

  override fun cancelExecutionsForWork(workId: Long, reason: String) = db.sql(
    cancelExecutions("e.work_id = :workId"),
  ).bind("now", java.time.LocalDateTime.now()).bind("reason", reason).bind("workId", workId).map(::cancellation).all()

  private fun cancelExecutions(scope: String) = """
    WITH previous AS (
      SELECT e.id, e.status FROM executions e
      WHERE $scope AND e.status IN ('PROPOSED', 'AGREED') AND e.date + e.start_time > :now
        AND NOT EXISTS (SELECT 1 FROM execution_results r WHERE r.execution_id = e.id)
      FOR UPDATE
    )
    UPDATE executions e SET status = 'CANCELLED', cancel_reason = :reason FROM previous WHERE e.id = previous.id
    RETURNING e.id, previous.status AS previous_status
  """.trimIndent()

  private fun cancellation(row: Readable) = Cancellation(row.column("id"), row.column("previous_status"))
}
