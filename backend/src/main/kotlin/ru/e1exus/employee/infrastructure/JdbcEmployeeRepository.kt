package ru.e1exus.employee.infrastructure

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import ru.e1exus.employee.application.port.EmployeeRepository
import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import java.sql.Date
import java.sql.Time
import java.time.LocalDate
import java.time.LocalTime

@Repository
class JdbcEmployeeRepository(
  private val jdbc: JdbcTemplate
) : EmployeeRepository {

  private val employeeMapper = RowMapper { rs, _ ->
    Employee(rs.getLong("id"), rs.getString("name"))
  }

  private val availabilityMapper = RowMapper { rs, _ ->
    Availability(
      rs.getLong("id"),
      rs.getLong("employee_id"),
      rs.getDate("date").toLocalDate(),
      rs.getTime("start_time").toLocalTime(),
      rs.getTime("end_time").toLocalTime()
    )
  }

  override fun create(name: String): Long =
    jdbc.queryForObject(
      "INSERT INTO employees (name) VALUES (?) RETURNING id",
      Long::class.java,
      name
    )!!

  override fun find(id: Long): Employee? =
    jdbc.query("SELECT * FROM employees WHERE id = ?", employeeMapper, id).firstOrNull()

  override fun findForUpdate(id: Long): Employee? =
    jdbc.query("SELECT * FROM employees WHERE id = ? FOR UPDATE", employeeMapper, id).firstOrNull()

  override fun findAll(): List<Employee> =
    jdbc.query("SELECT * FROM employees ORDER BY id", employeeMapper)

  override fun addAvailability(
    employeeId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime
  ): Long = jdbc.queryForObject(
    """
      INSERT INTO availability (employee_id, date, start_time, end_time)
      VALUES (?, ?, ?, ?)
      RETURNING id
    """.trimIndent(),
    Long::class.java,
    employeeId, Date.valueOf(date), Time.valueOf(start), Time.valueOf(end)
  )!!

  override fun findAvailability(id: Long): Availability? =
    jdbc.query("SELECT * FROM availability WHERE id = ?", availabilityMapper, id).firstOrNull()

  override fun findAvailabilityByEmployee(employeeId: Long): List<Availability> =
    jdbc.query(
      "SELECT * FROM availability WHERE employee_id = ? ORDER BY date, start_time",
      availabilityMapper,
      employeeId
    )

  override fun findAvailabilityByDate(employeeId: Long, date: LocalDate): List<Availability> =
    jdbc.query(
      "SELECT * FROM availability WHERE employee_id = ? AND date = ? ORDER BY start_time",
      availabilityMapper,
      employeeId, Date.valueOf(date)
    )

  override fun updateAvailability(id: Long, date: LocalDate, start: LocalTime, end: LocalTime) {
    jdbc.update(
      "UPDATE availability SET date = ?, start_time = ?, end_time = ? WHERE id = ?",
      Date.valueOf(date), Time.valueOf(start), Time.valueOf(end), id
    )
  }

  override fun deleteAvailability(id: Long) {
    jdbc.update("DELETE FROM availability WHERE id = ?", id)
  }
}