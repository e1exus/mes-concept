package ru.e1exus.order.infrastructure

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.Order
import ru.e1exus.order.domain.OrderStatus
import java.sql.Date
import java.time.LocalDate

@Repository
class JdbcOrderRepository(
  private val jdbc: JdbcTemplate
) : OrderRepository {

  private val mapper = RowMapper { rs, _ ->
    Order(
      rs.getLong("id"),
      rs.getString("source"),
      rs.getString("boat_model"),
      rs.getString("configuration"),
      rs.getString("description"),
      rs.getDate("deadline").toLocalDate(),
      OrderStatus.valueOf(rs.getString("status")),
      rs.getBoolean("customer_accepted"),
      rs.getString("cancel_reason")
    )
  }

  override fun create(
    source: String,
    model: String,
    configuration: String,
    description: String?,
    deadline: LocalDate
  ): Long = jdbc.queryForObject(
    """
      INSERT INTO orders (source, boat_model, configuration, description, deadline, status)
      VALUES (?, ?, ?, ?, ?, 'REGISTERED')
      RETURNING id
    """.trimIndent(),
    Long::class.java,
    source, model, configuration, description, Date.valueOf(deadline)
  )!!

  override fun find(id: Long): Order? =
    jdbc.query("SELECT * FROM orders WHERE id = ?", mapper, id).firstOrNull()

  override fun findForUpdate(id: Long): Order? =
    jdbc.query("SELECT * FROM orders WHERE id = ? FOR UPDATE", mapper, id).firstOrNull()

  override fun findAll(): List<Order> =
    jdbc.query("SELECT * FROM orders ORDER BY id DESC", mapper)

  override fun update(id: Long, configuration: String, description: String?, deadline: LocalDate) {
    jdbc.update(
      "UPDATE orders SET configuration = ?, description = ?, deadline = ? WHERE id = ?",
      configuration, description, Date.valueOf(deadline), id
    )
  }

  override fun updateStatus(id: Long, status: OrderStatus) {
    jdbc.update("UPDATE orders SET status = ? WHERE id = ?", status.name, id)
  }

  override fun accept(id: Long) {
    jdbc.update(
      "UPDATE orders SET customer_accepted = TRUE WHERE id = ?",
      id
    )
  }

  override fun complete(id: Long) {
    jdbc.update(
      "UPDATE orders SET status = 'COMPLETED' WHERE id = ?",
      id
    )
  }

  override fun cancel(id: Long, reason: String) {
    jdbc.update(
      "UPDATE orders SET status = 'CANCELLED', cancel_reason = ? WHERE id = ?",
      reason, id
    )
  }
}