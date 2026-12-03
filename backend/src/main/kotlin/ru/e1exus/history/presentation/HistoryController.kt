package ru.e1exus.history.presentation

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import ru.e1exus.history.application.HistoryService

@RestController
@RequestMapping("/api/orders")
@Tag(name = "История", description = "Журнал событий производственных заказов")
class HistoryController(
  private val service: HistoryService,
) {

  @GetMapping("/{id}/history")
  @Operation(
    summary = "Получить историю заказа",
    description = "Возвращает события заказа и его работ в хронологическом порядке. События не удаляются при отмене.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "История получена"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Заказ не найден"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun getOrderHistory(
    @Parameter(description = "Идентификатор заказа", example = "1")
    @PathVariable id: Long,
  ) = service.getOrderHistory(id)
}
