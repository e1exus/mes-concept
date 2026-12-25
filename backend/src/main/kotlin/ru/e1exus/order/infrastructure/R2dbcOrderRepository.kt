package ru.e1exus.order.infrastructure

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.ConfigurationDocument
import ru.e1exus.order.domain.Order
import ru.e1exus.order.domain.OrderStatus
import java.time.LocalDate

@Repository
class R2dbcOrderRepository(private val db: DatabaseClient) : OrderRepository {
  override fun create(source: String, model: String, configuration: String, description: String?, deadline: LocalDate) = db.sql(
    """
      INSERT INTO orders (source, boat_model, configuration, description, deadline, status)
      VALUES (:source, :model, :configuration, :description, :deadline, 'REGISTERED')
      RETURNING id
    """.trimIndent(),
  )
    .bind("source", source).bind("model", model)
    .bind("configuration", configuration).bindNullable("description", description).bind("deadline", deadline)
    .map { it.column<Long>("id") }.one()

  private val selectOrder = """
    SELECT o.id, o.source, o.boat_model, o.configuration, o.description, o.deadline, o.status,
      o.customer_accepted, o.cancel_reason, o.feedback, o.configuration_filename,
      EXISTS (SELECT 1 FROM works w WHERE w.order_id = o.id) AND NOT EXISTS (
        SELECT 1 FROM works w WHERE w.order_id = o.id AND w.status NOT IN ('COMPLETED', 'CANCELLED')
      ) AS ready_for_handover
    FROM orders o
  """.trimIndent()

  override fun find(id: Long) = db.sql("$selectOrder WHERE o.id = :id").bind("id", id).map(::order).one()

  override fun findForUpdate(id: Long) = db.sql("$selectOrder WHERE o.id = :id FOR UPDATE OF o").bind("id", id).map(::order).one()

  override fun findAll(archived: Boolean?) = db.sql(
    """
    $selectOrder WHERE CAST(:archived AS BOOLEAN) IS NULL OR (o.status IN ('COMPLETED', 'CANCELLED')) = :archived
    ORDER BY o.id DESC
    """.trimIndent(),
  ).bindNullable("archived", archived).map(::order).all()

  override fun saveDocument(id: Long, document: ConfigurationDocument?) = db.sql(
    """
    UPDATE orders SET configuration_filename = :filename, configuration_document = :content WHERE id = :id
    """.trimIndent(),
  ).bind("id", id).bindNullable("filename", document?.filename).bindNullable("content", document?.content).then()

  override fun findDocument(id: Long) = db.sql("SELECT configuration_filename, configuration_document FROM orders WHERE id = :id AND configuration_document IS NOT NULL")
    .bind("id", id).map { ConfigurationDocument(it.column("configuration_filename"), it.column("configuration_document")) }.one()

  override fun saveFeedback(id: Long, feedback: String?) = db.sql("UPDATE orders SET feedback = :feedback WHERE id = :id")
    .bind("id", id).bindNullable("feedback", feedback).then()

  override fun update(id: Long, configuration: String, description: String?, deadline: LocalDate) = db.sql("UPDATE orders SET configuration = :configuration, description = :description, deadline = :deadline WHERE id = :id")
    .bind("id", id).bind("configuration", configuration).bindNullable("description", description)
    .bind("deadline", deadline).then()

  override fun updateStatus(id: Long, status: OrderStatus) = db.sql("UPDATE orders SET status = :status WHERE id = :id").bind("status", status.name).bind("id", id).then()

  override fun accept(id: Long) = db.sql("UPDATE orders SET customer_accepted = TRUE WHERE id = :id").bind("id", id).then()

  override fun complete(id: Long) = updateStatus(id, OrderStatus.COMPLETED)

  override fun cancel(id: Long, reason: String) = db.sql("UPDATE orders SET status = 'CANCELLED', cancel_reason = :reason WHERE id = :id")
    .bind("reason", reason).bind("id", id).then()

  private fun order(row: Readable) = Order(
    row.column("id"),
    row.column("source"),
    row.column("boat_model"),
    row.column("configuration"),
    row.get("description", String::class.java),
    row.column("deadline"),
    OrderStatus.valueOf(row.column("status")),
    row.column("customer_accepted"),
    row.get("cancel_reason", String::class.java),
    row.get("feedback", String::class.java),
    row.get("configuration_filename", String::class.java),
    row.column("ready_for_handover"),
  )
}
