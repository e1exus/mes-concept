package ru.e1exus.employee.application

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.employee.application.port.EmployeeRepository
import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import ru.e1exus.history.application.port.EventRepository
import java.time.LocalDate
import java.time.LocalTime
import ru.e1exus.employee.application.port.SessionConflictPort
import org.slf4j.LoggerFactory

@Service
class EmployeeService(
  private val employees: EmployeeRepository,
  private val events: EventRepository,
  private val conflicts: SessionConflictPort
) {
  private val logger = LoggerFactory.getLogger(EmployeeService::class.java)

  @Transactional
  fun create(name: String): Employee {
    val id = employees.create(name)
    events.save("EMPLOYEE_CREATED", "Создан сотрудник: $name")
    logger.info("Создан сотрудник id={}", id)
    return get(id)
  }

  fun get(id: Long): Employee =
    employees.find(id) ?: throw NotFoundException("Сотрудник не найден")

  fun list(): List<Employee> = employees.findAll()

  fun listAvailability(employeeId: Long): List<Availability> {
    get(employeeId)
    return employees.findAvailabilityByEmployee(employeeId)
  }

  @Transactional
  fun addAvailability(
    employeeId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime
  ): Availability {
    lockEmployee(employeeId)
    validateInterval(start, end)
    checkOverlap(employeeId, date, start, end)

    val id = employees.addAvailability(employeeId, date, start, end)
    conflicts.cancelUnavailable(employeeId)
    events.save("AVAILABILITY_CREATED", "Добавлена доступность сотрудника $employeeId: $date $start–$end")
    logger.info(
      "Добавлена доступность id={}, employeeId={}, date={}, start={}, end={}",
      id, employeeId, date, start, end
    )

    return employees.findAvailability(id)!!
  }

  @Transactional
  fun updateAvailability(
    employeeId: Long,
    intervalId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime
  ): Availability {
    lockEmployee(employeeId)

    val interval = employees.findAvailability(intervalId)
      ?: throw NotFoundException("Интервал не найден")

    if (interval.employeeId != employeeId) {
      throw NotFoundException("Интервал не найден у этого сотрудника")
    }

    validateInterval(start, end)
    checkOverlap(employeeId, date, start, end, intervalId)

    employees.updateAvailability(intervalId, date, start, end)
    conflicts.cancelUnavailable(employeeId)
    events.save(
      "AVAILABILITY_UPDATED",
      "Изменена доступность сотрудника $employeeId: ${interval.date} ${interval.startTime}–${interval.endTime} → $date $start–$end"
    )

    logger.info(
      "Изменена доступность id={}, employeeId={}, date={}, start={}, end={}",
      intervalId, employeeId, date, start, end
    )

    return employees.findAvailability(intervalId)!!
  }

  @Transactional
  fun deleteAvailability(employeeId: Long, intervalId: Long) {
    lockEmployee(employeeId)

    val interval = employees.findAvailability(intervalId)
      ?: throw NotFoundException("Интервал не найден")

    if (interval.employeeId != employeeId) {
      throw NotFoundException("Интервал не найден у этого сотрудника")
    }

    employees.deleteAvailability(intervalId)
    conflicts.cancelUnavailable(employeeId)
    events.save(
      "AVAILABILITY_DELETED",
      "Удалена доступность сотрудника $employeeId: ${interval.date} ${interval.startTime}–${interval.endTime}"
    )

    logger.warn(
      "Удалена доступность id={}, employeeId={}",
      intervalId, employeeId
    )
  }

  fun isAvailable(
    employeeId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime
  ): Boolean {
    get(employeeId)
    validateInterval(start, end)

    return employees.findAvailabilityByDate(employeeId, date).any {
      it.startTime <= start && it.endTime >= end
    }
  }

  private fun lockEmployee(id: Long) {
    employees.findForUpdate(id) ?: throw NotFoundException("Сотрудник не найден")
  }

  private fun validateInterval(start: LocalTime, end: LocalTime) {
    if (end <= start) {
      throw ConflictException("Время окончания должно быть позже начала")
    }
  }

  private fun checkOverlap(
    employeeId: Long,
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    excludeId: Long? = null
  ) {
    val overlaps = employees.findAvailabilityByDate(employeeId, date).any {
      it.id != excludeId && start < it.endTime && end > it.startTime
    }

    if (overlaps) {
      throw ConflictException("Интервал пересекается с существующей доступностью")
    }
  }
}