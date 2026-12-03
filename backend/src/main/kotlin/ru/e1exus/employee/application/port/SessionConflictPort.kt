package ru.e1exus.employee.application.port

import reactor.core.publisher.Mono

interface SessionConflictPort {
  fun cancelUnavailable(employeeId: Long): Mono<Void>
}
