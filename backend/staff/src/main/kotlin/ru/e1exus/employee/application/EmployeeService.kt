package ru.e1exus.employee.application

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.common.application.change
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.InvalidInputException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.employee.application.port.EmployeeRepository
import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import ru.e1exus.employee.infrastructure.StaffOutbox
import java.time.LocalDate
import java.time.LocalTime

@Service
class EmployeeService(
  private val employees: EmployeeRepository,
  private val outbox: StaffOutbox,
) {
  private val logger = LoggerFactory.getLogger(EmployeeService::class.java)

  @Transactional
  fun create(name: String): Mono<Employee> {
    if (name.isBlank() || name.length > 200) throw InvalidInputException("name: укажите имя сотрудника до 200 символов")
    return employees.create(name).flatMap { id ->
      outbox.save(id, "EMPLOYEE_CREATED", "Создан сотрудник: $name").then(get(id))
    }.doOnNext { logger.info("Создан сотрудник id={}", it.id) }
  }

  fun get(id: Long) = employees.find(id).orNotFound("Сотрудник не найден")

  fun list() = employees.findAll()

  fun listAvailability(employeeId: Long) = get(employeeId).thenMany(employees.findAvailabilityByEmployee(employeeId))

  @Transactional
  fun addAvailability(employeeId: Long, date: LocalDate, start: LocalTime, end: LocalTime): Mono<Availability> = lockEmployee(employeeId).flatMap {
    checkInterval(employeeId, date, start, end).then(employees.addAvailability(employeeId, date, start, end))
  }.flatMap { id ->
    outbox.save(employeeId, "AVAILABILITY_CREATED", "Добавлена доступность сотрудника $employeeId: $date $start–$end")
      .then(getAvailability(id))
  }.doOnNext { logger.info("Добавлена доступность id={}, employeeId={}", it.id, employeeId) }

  @Transactional
  fun updateAvailability(employeeId: Long, intervalId: Long, date: LocalDate, start: LocalTime, end: LocalTime): Mono<Availability> = lockEmployee(employeeId).then(getAvailability(intervalId, employeeId)).flatMap { interval ->
    checkInterval(employeeId, date, start, end, intervalId)
      .then(employees.updateAvailability(intervalId, date, start, end))
      .then(
        outbox.save(
          employeeId,
          "AVAILABILITY_UPDATED",
          "Изменена доступность сотрудника $employeeId: ${interval.date} ${interval.startTime}–${interval.endTime} → $date $start–$end",
          listOfNotNull(change("date", interval.date, date), change("startTime", interval.startTime, start), change("endTime", interval.endTime, end)),
        ),
      )
      .then(getAvailability(intervalId))
  }.doOnNext { logger.info("Изменена доступность id={}, employeeId={}", intervalId, employeeId) }

  @Transactional
  fun deleteAvailability(employeeId: Long, intervalId: Long): Mono<Void> = lockEmployee(employeeId).then(getAvailability(intervalId, employeeId)).flatMap { interval ->
    employees.deleteAvailability(intervalId)
      .then(
        outbox.save(
          employeeId,
          "AVAILABILITY_DELETED",
          "Удалена доступность сотрудника $employeeId: ${interval.date} ${interval.startTime}–${interval.endTime}",
        ),
      )
  }.doOnSuccess { logger.warn("Удалена доступность id={}, employeeId={}", intervalId, employeeId) }

  fun checkAvailability(creatorId: Long, employeeIds: List<Long>, date: LocalDate, start: LocalTime, end: LocalTime): Mono<List<Long>> {
    validateInterval(start, end)
    val ids = if (creatorId == 0L) employeeIds else (employeeIds + creatorId).distinct()
    if (ids.isEmpty()) return Mono.just(emptyList())

    return employees.checkAvailability(ids, date, start, end).map { availability ->
      if (creatorId != 0L && creatorId !in availability) throw NotFoundException("Инициатор не найден")
      employeeIds.filter { id -> !(availability[id] ?: throw NotFoundException("Сотрудник $id не найден")) }
    }
  }

  private fun lockEmployee(id: Long) = employees.findForUpdate(id).orNotFound("Сотрудник не найден")

  private fun getAvailability(id: Long) = employees.findAvailability(id).orNotFound("Интервал не найден")

  private fun getAvailability(id: Long, employeeId: Long) = getAvailability(id).map { interval ->
    if (interval.employeeId != employeeId) throw NotFoundException("Интервал не найден у этого сотрудника")
    interval
  }

  private fun validateInterval(start: LocalTime, end: LocalTime) {
    if (end <= start) throw ConflictException("Время окончания должно быть позже начала")
  }

  private fun checkInterval(employeeId: Long, date: LocalDate, start: LocalTime, end: LocalTime, excludeId: Long? = null): Mono<Void> {
    validateInterval(start, end)
    return employees.findAvailabilityByDate(employeeId, date).collectList().flatMap { intervals ->
      if (intervals.any { it.id != excludeId && start < it.endTime && end > it.startTime }) {
        throw ConflictException("Интервал пересекается с существующей доступностью")
      }
      Mono.empty()
    }
  }
}
