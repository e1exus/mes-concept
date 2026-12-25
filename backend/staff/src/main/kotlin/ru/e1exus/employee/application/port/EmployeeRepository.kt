package ru.e1exus.employee.application.port

import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import java.time.LocalDate
import java.time.LocalTime

interface EmployeeRepository {
  fun create(name: String): Mono<Long>
  fun find(id: Long): Mono<Employee>
  fun findForUpdate(id: Long): Mono<Employee>
  fun findAll(): Flux<Employee>
  fun addAvailability(employeeId: Long, date: LocalDate, start: LocalTime, end: LocalTime): Mono<Long>
  fun findAvailability(id: Long): Mono<Availability>
  fun findAvailabilityByEmployee(employeeId: Long): Flux<Availability>
  fun findAvailabilityByDate(employeeId: Long, date: LocalDate): Flux<Availability>
  fun checkAvailability(ids: List<Long>, date: LocalDate, start: LocalTime, end: LocalTime): Mono<Map<Long, Boolean>>
  fun updateAvailability(id: Long, date: LocalDate, start: LocalTime, end: LocalTime): Mono<Void>
  fun deleteAvailability(id: Long): Mono<Void>
}
