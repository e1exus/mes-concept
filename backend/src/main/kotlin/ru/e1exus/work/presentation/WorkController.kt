package ru.e1exus.work.presentation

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
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireOrders
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.work.application.WorkService
import ru.e1exus.work.domain.Work
import java.time.LocalDate

data class WorkRequest(
  @field:Schema(description = "Название этапа производства", example = "Покраска")
  val stage: String,

  @field:Schema(description = "Название работы", example = "Покраска корпуса")
  val title: String,

  @field:Schema(description = "Описание работы")
  val description: String? = null,

  @field:Schema(description = "Срок работы, необязательный", example = "2026-11-15")
  val deadline: LocalDate? = null,

  @field:Schema(description = "Минимальное количество участников", example = "2", minimum = "1")
  val minParticipants: Int,
)

data class CancelWorkRequest(
  @field:Schema(description = "Причина отмены", example = "Работа больше не требуется")
  val reason: String,
)

@RestController
@Tag(name = "Работы", description = "Производственные работы внутри заказов")
class WorkController(
  private val service: WorkService,
) {

  @PostMapping("/api/orders/{orderId}/works")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Создать работу", description = "Добавляет работу в заказ. Первая работа переводит заказ в состояние «Не начат».")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "201", description = "Работа создана"),
      ApiResponse(responseCode = "400", description = "Некорректные данные"),
      ApiResponse(responseCode = "404", description = "Заказ не найден"),
      ApiResponse(responseCode = "409", description = "Заказ закрыт"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun create(
    @Parameter(description = "Идентификатор заказа") @PathVariable orderId: Long,
    @RequestBody request: WorkRequest,
  ): Mono<Work> {
    validateWork(request)
    val actor = currentAccount()
    actor.requireOrders()
    return service.create(orderId, request.stage, request.title, request.description, request.deadline, request.minParticipants).asAccount(actor)
  }

  @GetMapping("/api/orders/{orderId}/works")
  @Operation(summary = "Получить работы заказа")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Список получен"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Заказ не найден"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun list(@Parameter(description = "Идентификатор заказа") @PathVariable orderId: Long) = currentAccount().let { actor ->
    actor.requireOrders()
    service.list(orderId)
  }

  @GetMapping("/api/works/{id}")
  @Operation(summary = "Получить работу")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Работа найдена"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Работа не найдена"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun get(@Parameter(description = "Идентификатор работы") @PathVariable id: Long) = service.get(id)

  @PutMapping("/api/works/{id}")
  @Operation(summary = "Изменить работу", description = "Изменяет поля работы, если заказ и работа не закрыты.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Работа изменена"),
      ApiResponse(responseCode = "400", description = "Некорректные данные"),
      ApiResponse(responseCode = "404", description = "Работа не найдена"),
      ApiResponse(responseCode = "409", description = "Изменение запрещено"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun update(
    @Parameter(description = "Идентификатор работы") @PathVariable id: Long,
    @RequestBody request: WorkRequest,
  ): Mono<Work> {
    validateWork(request)
    val actor = currentAccount()
    actor.requireOrders()
    return service.update(id, request.stage, request.title, request.description, request.deadline, request.minParticipants).asAccount(actor)
  }

  @PostMapping("/api/works/{id}/cancel")
  @Operation(summary = "Отменить работу", description = "Отменяет незавершённую работу с обязательной причиной.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Работа отменена"),
      ApiResponse(responseCode = "400", description = "Не указана причина или неверный идентификатор"),
      ApiResponse(responseCode = "404", description = "Работа не найдена"),
      ApiResponse(responseCode = "409", description = "Работу нельзя отменить"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun cancel(
    @Parameter(description = "Идентификатор работы") @PathVariable id: Long,
    @RequestBody request: CancelWorkRequest,
  ): Mono<Work> {
    validateInput(request.reason.isNotBlank(), "reason: укажите причину отмены")
    val actor = currentAccount()
    actor.requireOrders()
    return service.cancel(id, request.reason).asAccount(actor)
  }

  private fun validateWork(request: WorkRequest) {
    validateInput(request.stage.isNotBlank() && request.stage.length <= 200, "stage: укажите этап до 200 символов")
    validateInput(request.title.isNotBlank() && request.title.length <= 200, "title: укажите название до 200 символов")
    validateInput(request.minParticipants >= 1, "minParticipants: укажите хотя бы одного участника")
  }
}
