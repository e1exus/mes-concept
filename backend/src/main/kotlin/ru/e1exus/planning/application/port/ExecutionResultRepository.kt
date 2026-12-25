package ru.e1exus.planning.application.port

import reactor.core.publisher.Mono
import ru.e1exus.planning.domain.ExecutionResult
import ru.e1exus.planning.domain.ResultType

interface ExecutionResultRepository {
  fun findByExecution(executionId: Long): Mono<ExecutionResult>
  fun create(
    executionId: Long,
    employeeId: Long,
    result: ResultType,
    report: String?,
    reason: String?,
  ): Mono<Void>
}
