package ru.e1exus.order.presentation

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import ru.e1exus.order.application.OrderService
import java.time.LocalDate

data class CreateOrderRequest(
  @field:NotBlank
  @field:Schema(description = "Источник заказа", example = "Сайт")
  val source: String,

  @field:NotBlank
  @field:Schema(description = "Модель лодки", example = "Моторная лодка М-5")
  val boatModel: String,

  @field:NotBlank
  @field:Schema(description = "Согласованная конфигурация лодки", example = "Алюминиевый корпус, мотор 40 л.с.")
  val configuration: String,

  @field:Schema(description = "Дополнительное описание")
  val description: String? = null,

  @field:NotNull
  @field:Schema(description = "Срок изготовления", example = "2026-12-20")
  val deadline: LocalDate?
)

data class UpdateOrderRequest(
  @field:NotBlank
  @field:Schema(description = "Новая конфигурация лодки")
  val configuration: String,

  @field:Schema(description = "Описание заказа")
  val description: String? = null,

  @field:NotNull
  @field:Schema(description = "Срок изготовления", example = "2026-12-25")
  val deadline: LocalDate?,

  @field:Schema(description = "Причина изменения срока, обязательна при его изменении")
  val reason: String? = null
)

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Заказы", description = "Создание, просмотр и изменение производственных заказов")
class OrderController(
  private val service: OrderService
) {

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Создать заказ", description = "Регистрирует заказ на изготовление лодки.")
  @ApiResponses(value = [
    ApiResponse(responseCode = "201", description = "Заказ создан"),
    ApiResponse(responseCode = "400", description = "Некорректные данные заказа"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun create(@Valid @RequestBody request: CreateOrderRequest) =
    service.create(request.source, request.boatModel, request.configuration, request.description, request.deadline!!)

  @GetMapping
  @Operation(summary = "Список заказов", description = "Возвращает все заказы, включая завершённые и отменённые.")
  @ApiResponses(value = [
    ApiResponse(responseCode = "200", description = "Список получен"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun list() = service.list()

  @GetMapping("/{id}")
  @Operation(summary = "Получить заказ")
  @ApiResponses(value = [
    ApiResponse(responseCode = "200", description = "Заказ найден"),
    ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
    ApiResponse(responseCode = "404", description = "Заказ не найден"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun get(@Parameter(description = "Идентификатор заказа") @PathVariable id: Long) = service.get(id)

  @PutMapping("/{id}")
  @Operation(summary = "Изменить заказ", description = "Изменяет конфигурацию, описание и срок. Изменение срока требует причины. Модель и источник менять нельзя.")
  @ApiResponses(value = [
    ApiResponse(responseCode = "200", description = "Заказ изменён"),
    ApiResponse(responseCode = "400", description = "Некорректные данные"),
    ApiResponse(responseCode = "404", description = "Заказ не найден"),
    ApiResponse(responseCode = "409", description = "Заказ закрыт или не указана причина изменения срока"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun update(
    @Parameter(description = "Идентификатор заказа") @PathVariable id: Long,
    @Valid @RequestBody request: UpdateOrderRequest
  ) = service.update(id, request.configuration, request.description, request.deadline!!, request.reason)
}