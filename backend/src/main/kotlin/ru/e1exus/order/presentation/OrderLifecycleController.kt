package ru.e1exus.order.presentation

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.order.application.OrderLifecycleService
import ru.e1exus.order.domain.Order

data class CancelOrderRequest(
  @field:Schema(description = "Обязательная причина отмены", example = "Клиент отказался от заказа")
  val reason: String,
)

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Жизненный цикл заказа", description = "Приёмка заказчиком, завершение и отмена заказа")
class OrderLifecycleController(
  private val service: OrderLifecycleService,
) {

  @PostMapping("/{id}/accept")
  @Operation(
    summary = "Подтвердить приёмку заказчиком",
    description = "Фиксирует, что заказчик принял результат производства. Сам заказ не завершается автоматически.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Приёмка подтверждена"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Заказ не найден"),
      ApiResponse(responseCode = "409", description = "Заказ закрыт или приёмка уже подтверждена"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun accept(
    @Parameter(description = "Идентификатор заказа")
    @PathVariable id: Long,
  ) = service.accept(id)

  @PostMapping("/{id}/complete")
  @Operation(
    summary = "Завершить заказ",
    description = "Разрешено только для ACTIVE, после приёмки заказчиком и когда все работы COMPLETED или CANCELLED.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Заказ завершён"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Заказ не найден"),
      ApiResponse(responseCode = "409", description = "Не выполнены условия завершения заказа"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun complete(
    @Parameter(description = "Идентификатор заказа")
    @PathVariable id: Long,
  ) = service.complete(id)

  @PostMapping("/{id}/cancel")
  @Operation(
    summary = "Отменить заказ",
    description = "Отменяет незакрытый заказ с причиной, отменяет открытые работы и связанные сессии. Завершённые работы сохраняются.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Заказ отменён"),
      ApiResponse(responseCode = "400", description = "Не указана причина или неверный идентификатор"),
      ApiResponse(responseCode = "404", description = "Заказ не найден"),
      ApiResponse(responseCode = "409", description = "Заказ уже закрыт"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun cancel(
    @Parameter(description = "Идентификатор заказа")
    @PathVariable id: Long,
    @RequestBody request: CancelOrderRequest,
  ): Mono<Order> {
    validateInput(request.reason.isNotBlank(), "reason: укажите причину отмены")
    return service.cancel(id, request.reason)
  }
}
