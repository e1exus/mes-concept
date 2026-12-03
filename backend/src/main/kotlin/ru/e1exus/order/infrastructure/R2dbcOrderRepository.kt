package ru.e1exus.order.infrastructure

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.Order
import ru.e1exus.order.domain.OrderStatus
import java.time.LocalDate

@Repository
class R2dbcOrderRepository(private val db: DatabaseClient) : OrderRepository {
  override fun create(source: String, model: String, configuration: String, description: String?, deadline: LocalDate) =
    db.sql("""
      INSERT INTO orders (source, boat_model, configuration, description, deadline, status)
      VALUES (:source, :model, :configuration, :description, :deadline, 'REGISTERED')
      RETURNING id
    """.trimIndent())
      .bind("source", source).bind("model", model)
      .bind("configuration", configuration).bindNullable("description", description).bind("deadline", deadline)
      .map { it.column<Long>("id") }.one()

  override fun find(id: Long) =
    db.sql("SELECT * FROM orders WHERE id = :id").bind("id", id).map(::order).one()

  override fun findForUpdate(id: Long) =
    db.sql("SELECT * FROM orders WHERE id = :id FOR UPDATE").bind("id", id).map(::order).one()

  override fun findAll() =
    db.sql("SELECT * FROM orders ORDER BY id DESC").map(::order).all()

  override fun update(id: Long, configuration: String, description: String?, deadline: LocalDate) =
    db.sql("UPDATE orders SET configuration = :configuration, description = :description, deadline = :deadline WHERE id = :id")
      .bind("id", id).bind("configuration", configuration).bindNullable("description", description)
      .bind("deadline", deadline).then()

  override fun updateStatus(id: Long, status: OrderStatus) =
    db.sql("UPDATE orders SET status = :status WHERE id = :id").bind("status", status.name).bind("id", id).then()

  override fun accept(id: Long) =
    db.sql("UPDATE orders SET customer_accepted = TRUE WHERE id = :id").bind("id", id).then()

  override fun complete(id: Long) = updateStatus(id, OrderStatus.COMPLETED)

  override fun cancel(id: Long, reason: String) =
    db.sql("UPDATE orders SET status = 'CANCELLED', cancel_reason = :reason WHERE id = :id")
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
    row.get("cancel_reason", String::class.java)
  )
}
