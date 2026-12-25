package ru.e1exus.planning.application

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.e1exus.access.authorize
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.infrastructure.column
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.planning.application.port.ExecutionRepository
import ru.e1exus.planning.application.port.ExecutionResultRepository
import ru.e1exus.work.application.port.WorkRepository
import java.time.OffsetDateTime

data class ResultComment(val id: Long, val executionId: Long, val employeeId: Long, val content: String, val createdAt: OffsetDateTime)

@Service
class ResultComments(
  private val db: DatabaseClient,
  private val results: ExecutionResultRepository,
  private val executions: ExecutionRepository,
  private val works: WorkRepository,
  private val events: EventRepository,
) {
  fun list(id: Long) = results.findByExecution(id).orNotFound("Результат не найден").thenMany(
    db.sql("SELECT * FROM result_comments WHERE execution_id = :id ORDER BY id").bind("id", id).map(::comment).all(),
  )

  @Transactional
  fun create(id: Long, employee: Long, content: String) = results.findByExecution(id).orNotFound("Результат не найден").flatMap { result ->
    validateInput(content.isNotBlank(), "Укажите текст комментария")
    authorize(employee != result.employeeId)
    executions.findParticipants(id).any { it.employeeId == employee && it.accepted == true }.flatMap { participant ->
      authorize(participant)
      executions.find(id).orNotFound("Выполнение не найдено").flatMap { execution ->
        works.find(execution.workId).orNotFound("Работа не найдена").flatMap { work ->
          db.sql("INSERT INTO result_comments (execution_id, employee_id, content) VALUES (:id, :employee, :content) RETURNING *")
            .bind("id", id).bind("employee", employee).bind("content", content).map(::comment).one()
            .flatMap { events.save("RESULT_COMMENT_ADDED", "Добавлен комментарий ${it.id}", work.orderId, work.id).thenReturn(it) }
        }
      }
    }
  }

  private fun comment(row: Readable) = ResultComment(
    row.column("id"),
    row.column("execution_id"),
    row.column("employee_id"),
    row.column("content"),
    row.column("created_at"),
  )
}
