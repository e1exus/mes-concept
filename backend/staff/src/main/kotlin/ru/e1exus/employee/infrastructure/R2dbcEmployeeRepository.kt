package ru.e1exus.employee.infrastructure

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.column
import ru.e1exus.employee.application.port.EmployeeRepository
import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import java.time.LocalDate
import java.time.LocalTime

@Repository
class R2dbcEmployeeRepository(private val db: DatabaseClient) : EmployeeRepository {
  override fun create(name: String) = db.sql("INSERT INTO employees (name) VALUES (:name) RETURNING id")
    .bind("name", name).map { it.column<Long>("id") }.one()

  override fun find(id: Long) = db.sql("SELECT * FROM employees WHERE id = :id").bind("id", id).map(::employee).one()

  override fun findForUpdate(id: Long) = db.sql("SELECT * FROM employees WHERE id = :id FOR UPDATE").bind("id", id).map(::employee).one()

  override fun findAll() = db.sql("SELECT * FROM employees ORDER BY id").map(::employee).all()

  override fun addAvailability(employeeId: Long, date: LocalDate, start: LocalTime, end: LocalTime) = db.sql(
    """
      INSERT INTO availability (employee_id, date, start_time, end_time)
      VALUES (:employeeId, :date, :start, :end) RETURNING id
    """.trimIndent(),
  )
    .bind("employeeId", employeeId).bind("date", date).bind("start", start).bind("end", end)
    .map { it.column<Long>("id") }.one()

  override fun findAvailability(id: Long) = db.sql("SELECT * FROM availability WHERE id = :id").bind("id", id).map(::availability).one()

  override fun findAvailabilityByEmployee(employeeId: Long) = db.sql("SELECT * FROM availability WHERE employee_id = :employeeId ORDER BY date, start_time")
    .bind("employeeId", employeeId).map(::availability).all()

  override fun findAvailabilityByDate(employeeId: Long, date: LocalDate) = db.sql("SELECT * FROM availability WHERE employee_id = :employeeId AND date = :date ORDER BY start_time")
    .bind("employeeId", employeeId).bind("date", date).map(::availability).all()

  override fun checkAvailability(ids: List<Long>, date: LocalDate, start: LocalTime, end: LocalTime) = db.sql(
    """
      SELECT e.id, EXISTS (
        SELECT 1 FROM availability a
        WHERE a.employee_id = e.id AND a.date = :date AND a.start_time <= :start AND a.end_time >= :end
      ) AS available
      FROM employees e WHERE e.id IN (:ids)
    """.trimIndent(),
  )
    .bind("ids", ids).bind("date", date).bind("start", start).bind("end", end)
    .map { it.column<Long>("id") to it.column<Boolean>("available") }
    .all().collectMap({ it.first }, { it.second })

  override fun updateAvailability(id: Long, date: LocalDate, start: LocalTime, end: LocalTime) = db.sql("UPDATE availability SET date = :date, start_time = :start, end_time = :end WHERE id = :id")
    .bind("id", id).bind("date", date).bind("start", start).bind("end", end).then()

  override fun deleteAvailability(id: Long) = db.sql("DELETE FROM availability WHERE id = :id").bind("id", id).then()

  private fun employee(row: Readable) = Employee(row.column("id"), row.column("name"))

  private fun availability(row: Readable) = Availability(
    row.column("id"),
    row.column("employee_id"),
    row.column("date"),
    row.column("start_time"),
    row.column("end_time"),
  )
}
