package ru.e1exus.planning.presentation

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireEmployee
import ru.e1exus.access.requirePlanning
import ru.e1exus.common.domain.InvalidInputException
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.planning.application.PlanningService
import ru.e1exus.planning.domain.ExecutionDetails
import java.time.LocalDate
import java.time.LocalTime

data class ProposeExecutionRequest(
  @field:Schema(description = "Идентификатор инициатора", example = "1")
  val creatorId: Long,

  @field:Schema(description = "Дата выполнения", example = "2026-10-23")
  val date: LocalDate,

  @field:Schema(description = "Время начала", example = "10:00")
  val startTime: LocalTime,

  @field:Schema(description = "Время окончания", example = "12:00")
  val endTime: LocalTime,

  @field:Schema(description = "Идентификаторы приглашённых сотрудников", example = "[1, 2]")
  val participantIds: List<Long>,
)

data class ExecutionResponseRequest(
  @field:Schema(description = "Идентификатор отвечающего сотрудника", example = "2")
  val employeeId: Long,

  @field:Schema(description = "true — принять приглашение, false — отказаться", example = "true")
  val accepted: Boolean?,
)

data class CancelExecutionRequest(
  @field:Schema(description = "Причина отмены", example = "Изменились производственные планы")
  val reason: String,
)

@RestController
@Tag(name = "Планирование", description = "Предложения, согласование и отмена рабочих сессий")
class ExecutionController(
  private val service: PlanningService,
) {

  @PostMapping("/api/works/{workId}/executions")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
    summary = "Предложить выполнение",
    description = "Создаёт предложение для работы. Все приглашённые должны быть доступны. Инициатор, включивший себя в список, соглашается автоматически.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "201", description = "Предложение создано"),
      ApiResponse(responseCode = "400", description = "Неверные поля, время или идентификатор"),
      ApiResponse(responseCode = "404", description = "Работа или сотрудник не найден"),
      ApiResponse(responseCode = "409", description = "Недоступность, пересечение с сессией, недостаточный состав или закрытая работа"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
      ApiResponse(responseCode = "502", description = "Ошибка сервиса сотрудников"),
      ApiResponse(responseCode = "503", description = "Сервис сотрудников недоступен"),
      ApiResponse(responseCode = "504", description = "Истёк дедлайн вызова сервиса сотрудников"),
    ],
  )
  fun propose(
    @Parameter(description = "Идентификатор работы")
    @PathVariable workId: Long,
    @RequestBody request: ProposeExecutionRequest,
  ): Mono<ExecutionDetails> {
    validateInput(request.creatorId > 0, "creatorId: укажите положительный идентификатор")
    validateInput(
      request.participantIds.isNotEmpty() && request.participantIds.all { it > 0 },
      "participantIds: укажите положительные идентификаторы участников",
    )
    val actor = currentAccount()
    actor.requirePlanning()
    actor.requireEmployee(request.creatorId)
    return service.propose(workId, request.creatorId, request.date, request.startTime, request.endTime, request.participantIds).asAccount(actor)
  }

  @GetMapping("/api/works/{workId}/executions")
  @Operation(summary = "Получить выполнения работы", description = "Возвращает предложения и согласованные или отменённые сессии.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Список получен"),
      ApiResponse(responseCode = "400", description = "Неверный идентификатор"),
      ApiResponse(responseCode = "404", description = "Работа не найдена"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun list(
    @Parameter(description = "Идентификатор работы")
    @PathVariable workId: Long,
  ) = service.list(workId)

  @GetMapping("/api/executions/{id}")
  @Operation(summary = "Получить выполнение", description = "Возвращает сессию, участников и их ответы.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Выполнение найдено"),
      ApiResponse(responseCode = "400", description = "Неверный идентификатор"),
      ApiResponse(responseCode = "404", description = "Выполнение не найдено"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun get(
    @Parameter(description = "Идентификатор выполнения")
    @PathVariable id: Long,
  ) = service.get(id)

  @PostMapping("/api/executions/{id}/responses")
  @Operation(summary = "Ответить на приглашение", description = "Принимает или отклоняет участие. После согласия всех приглашённых выполнение становится согласованным. Отказ отменяет предложение.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Ответ сохранён"),
      ApiResponse(responseCode = "400", description = "Неверные данные или идентификатор"),
      ApiResponse(responseCode = "404", description = "Выполнение не найдено"),
      ApiResponse(responseCode = "409", description = "Участник не приглашён, уже ответил или возник конфликт"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
      ApiResponse(responseCode = "502", description = "Ошибка сервиса сотрудников"),
      ApiResponse(responseCode = "503", description = "Сервис сотрудников недоступен"),
      ApiResponse(responseCode = "504", description = "Истёк дедлайн вызова сервиса сотрудников"),
    ],
  )
  fun respond(
    @Parameter(description = "Идентификатор выполнения")
    @PathVariable id: Long,
    @RequestBody request: ExecutionResponseRequest,
  ): Mono<ExecutionDetails> {
    validateInput(request.employeeId > 0, "employeeId: укажите положительный идентификатор")
    val accepted = request.accepted ?: throw InvalidInputException("accepted: укажите ответ на приглашение")
    val actor = currentAccount()
    actor.requireEmployee(request.employeeId)
    return service.respond(id, request.employeeId, accepted).asAccount(actor)
  }

  @PostMapping("/api/executions/{id}/cancel")
  @Operation(summary = "Отменить выполнение", description = "Отменяет предложение или согласованную сессию с обязательной причиной. Состояние работы не меняется.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Выполнение отменено"),
      ApiResponse(responseCode = "400", description = "Не указана причина или неверный идентификатор"),
      ApiResponse(responseCode = "404", description = "Выполнение не найдено"),
      ApiResponse(responseCode = "409", description = "Выполнение уже отменено"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun cancel(
    @Parameter(description = "Идентификатор выполнения")
    @PathVariable id: Long,
    @RequestBody request: CancelExecutionRequest,
  ): Mono<ExecutionDetails> {
    validateInput(request.reason.isNotBlank(), "reason: укажите причину отмены")
    val actor = currentAccount()
    actor.requirePlanning()
    return service.cancel(id, request.reason).asAccount(actor)
  }
}
