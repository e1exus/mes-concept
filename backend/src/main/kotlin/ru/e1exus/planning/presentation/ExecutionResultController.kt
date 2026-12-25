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
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireEmployee
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.planning.application.ExecutionResultService
import ru.e1exus.planning.domain.ExecutionResult
import ru.e1exus.planning.domain.ResultType

data class SubmitResultRequest(
  @field:Schema(description = "Сотрудник, отправляющий отчёт", example = "1")
  val employeeId: Long,

  @field:Schema(
    description = "Результат выполнения: NOT_STARTED, WORKED или COMPLETED",
    example = "WORKED",
  )
  val result: ResultType,

  @field:Schema(description = "Описание выполненной работы. Обязательно для WORKED")
  val report: String? = null,

  @field:Schema(description = "Причина, например почему работа не началась")
  val reason: String? = null,
)

@RestController
@RequestMapping("/api/executions")
@Tag(name = "Результаты выполнения", description = "Фиксация фактических результатов согласованных сессий")
class ExecutionResultController(
  private val service: ExecutionResultService,
) {

  @PostMapping("/{id}/result")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
    summary = "Отчитаться о выполнении",
    description = "Согласованный участник отправляет единственный отчёт по сессии. WORKED требует описания. WORKED и COMPLETED меняют состояние работы и активируют заказ.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "201", description = "Отчёт сохранён"),
      ApiResponse(responseCode = "400", description = "Некорректные данные или значение результата"),
      ApiResponse(responseCode = "404", description = "Выполнение не найдено"),
      ApiResponse(responseCode = "409", description = "Нет согласования, сотрудник не участвует, отчёт уже есть, работа закрыта или отсутствует описание WORKED"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun submit(
    @Parameter(description = "Идентификатор сессии")
    @PathVariable id: Long,
    @RequestBody request: SubmitResultRequest,
  ): Mono<ExecutionResult> {
    validateInput(request.employeeId > 0, "employeeId: укажите положительный идентификатор")
    val actor = currentAccount()
    actor.requireEmployee(request.employeeId)
    return service.submit(id, request.employeeId, request.result, request.report, request.reason).asAccount(actor)
  }

  @GetMapping("/{id}/result")
  @Operation(
    summary = "Получить отчёт о выполнении",
    description = "Возвращает ранее сохранённый результат конкретной сессии.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Отчёт получен"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Выполнение или отчёт не найден"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun get(
    @Parameter(description = "Идентификатор сессии")
    @PathVariable id: Long,
  ) = service.get(id)
}
