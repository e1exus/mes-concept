package ru.e1exus.employee.application.port

interface SessionConflictPort {
  fun cancelUnavailable(employeeId: Long)
}