package ru.e1exus.employee.application.port

import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import java.time.LocalDate
import java.time.LocalTime

interface EmployeeRepository {
  fun create(name: String): Long
  fun find(id: Long): Employee?
  fun findForUpdate(id: Long): Employee?
  fun findAll(): List<Employee>
  fun addAvailability(employeeId: Long, date: LocalDate, start: LocalTime, end: LocalTime): Long
  fun findAvailability(id: Long): Availability?
  fun findAvailabilityByEmployee(employeeId: Long): List<Availability>
  fun findAvailabilityByDate(employeeId: Long, date: LocalDate): List<Availability>
  fun updateAvailability(id: Long, date: LocalDate, start: LocalTime, end: LocalTime)
  fun deleteAvailability(id: Long)
}