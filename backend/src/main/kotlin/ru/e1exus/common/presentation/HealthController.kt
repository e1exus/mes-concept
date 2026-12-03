package ru.e1exus.common.presentation

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/health")
@Tag(name = "Система", description = "Проверка работоспособности сервера")
class HealthController(
  private val db: DatabaseClient
) {

  @GetMapping
  @Operation(
    summary = "Проверить сервер",
    description = "Проверяет работу приложения и подключение к PostgreSQL."
  )
  @ApiResponse(responseCode = "200", description = "Сервер и база данных работают")
  @ApiResponse(responseCode = "500", description = "Не удалось проверить работу сервера")
  fun health() =
    db.sql("SELECT 1").then().thenReturn(mapOf("status" to "OK"))
}
