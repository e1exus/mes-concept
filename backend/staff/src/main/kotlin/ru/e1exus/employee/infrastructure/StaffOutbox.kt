package ru.e1exus.employee.infrastructure

import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.column
import ru.e1exus.staff.rpc.StaffEvent
import java.time.OffsetDateTime

@Repository
class StaffOutbox(private val db: DatabaseClient) {
  fun save(employeeId: Long, type: String, details: String) = db.sql("INSERT INTO staff_outbox(employee_id, event_type, details) VALUES (:employeeId, :type, :details)")
    .bind("employeeId", employeeId).bind("type", type).bind("details", details).then()

  fun next() = db.sql("SELECT * FROM staff_outbox ORDER BY id LIMIT 1").map {
    StaffEvent.newBuilder()
      .setId(it.column("id"))
      .setEmployeeId(it.column("employee_id"))
      .setType(it.column("event_type"))
      .setDetails(it.column("details"))
      .setOccurredAt(it.column<OffsetDateTime>("occurred_at").toString())
      .build()
  }.one()

  fun remove(id: Long) = db.sql("DELETE FROM staff_outbox WHERE id = :id").bind("id", id).then()
}
