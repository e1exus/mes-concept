package ru.e1exus.employee.presentation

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
import ru.e1exus.employee.application.EmployeeService
import java.time.LocalDate
import java.time.LocalTime

data class CreateEmployeeRequest(
  @field:NotBlank(message = "Укажите имя сотрудника")
  @field:Schema(description = "Имя сотрудника", example = "Иван Петров")
  val name: String
)

data class AvailabilityRequest(
  @field:NotNull(message = "Укажите дату")
  @field:Schema(description = "Дата доступности", example = "2026-10-23")
  val date: LocalDate?,

  @field:NotNull(message = "Укажите время начала")
  @field:Schema(description = "Начало интервала", example = "09:00")
  val startTime: LocalTime?,

  @field:NotNull(message = "Укажите время окончания")
  @field:Schema(description = "Конец интервала", example = "17:00")
  val endTime: LocalTime?
)

data class AvailabilityCheckResponse(
  @field:Schema(description = "Доступен ли сотрудник на протяжении всего интервала")
  val available: Boolean
)

@RestController
@RequestMapping("/api/employees")
@Tag(name = "Сотрудники", description = "Сотрудники и интервалы их доступности")
class EmployeeController(
  private val service: EmployeeService
) {

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Создать сотрудника", description = "Добавляет сотрудника для участия в производственных работах.")
  @ApiResponses(value = [
    ApiResponse(responseCode = "201", description = "Сотрудник создан"),
    ApiResponse(responseCode = "400", description = "Не указано имя или неверный JSON"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun create(@Valid @RequestBody request: CreateEmployeeRequest) =
    service.create(request.name)

  @GetMapping
  @Operation(summary = "Получить сотрудников")
  @ApiResponses(value = [
    ApiResponse(responseCode = "200", description = "Список сотрудников"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun list() = service.list()

  @GetMapping("/{id}")
  @Operation(summary = "Получить сотрудника")
  @ApiResponses(value = [
    ApiResponse(responseCode = "200", description = "Сотрудник найден"),
    ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
    ApiResponse(responseCode = "404", description = "Сотрудник не найден"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun get(
    @Parameter(description = "Идентификатор сотрудника", example = "1")
    @PathVariable id: Long
  ) = service.get(id)

  @PostMapping("/{id}/availability")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Добавить доступность", description = "Сохраняет интервал, когда сотрудник может работать. Пересечения запрещены.")
  @ApiResponses(value = [
    ApiResponse(responseCode = "201", description = "Интервал добавлен"),
    ApiResponse(responseCode = "400", description = "Не указана дата, время или неверный JSON"),
    ApiResponse(responseCode = "404", description = "Сотрудник не найден"),
    ApiResponse(responseCode = "409", description = "Некорректный или пересекающийся интервал"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun addAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
    @Valid @RequestBody request: AvailabilityRequest
  ) = service.addAvailability(id, request.date!!, request.startTime!!, request.endTime!!)

  @GetMapping("/{id}/availability")
  @Operation(summary = "Получить доступность", description = "Возвращает сохранённые интервалы сотрудника.")
  @ApiResponses(value = [
    ApiResponse(responseCode = "200", description = "Интервалы получены"),
    ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
    ApiResponse(responseCode = "404", description = "Сотрудник не найден"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun listAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long
  ) = service.listAvailability(id)

  @PutMapping("/{id}/availability/{intervalId}")
  @Operation(
    summary = "Изменить доступность",
    description = "Изменяет доступность. Если согласованное выполнение становится невозможным, оно автоматически отменяется."
  )
  @ApiResponses(value = [
    ApiResponse(responseCode = "200", description = "Интервал изменён"),
    ApiResponse(responseCode = "400", description = "Некорректные параметры или JSON"),
    ApiResponse(responseCode = "404", description = "Сотрудник или интервал не найден"),
    ApiResponse(responseCode = "409", description = "Некорректный или пересекающийся интервал"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun updateAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
    @Parameter(description = "Идентификатор интервала")
    @PathVariable intervalId: Long,
    @Valid @RequestBody request: AvailabilityRequest
  ) = service.updateAvailability(
    id, intervalId, request.date!!, request.startTime!!, request.endTime!!
  )

  @DeleteMapping("/{id}/availability/{intervalId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
    summary = "Удалить доступность",
    description = "Удаляет интервал. Согласованные будущие выполнения, ставшие невозможными, отменяются."
  )
  @ApiResponses(value = [
    ApiResponse(responseCode = "204", description = "Интервал удалён"),
    ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
    ApiResponse(responseCode = "404", description = "Сотрудник или интервал не найден"),
    ApiResponse(responseCode = "500", description = "Ошибка при сохранении доступности или отмене связанных выполнений")
  ])
  fun deleteAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
    @Parameter(description = "Идентификатор интервала")
    @PathVariable intervalId: Long
  ) = service.deleteAvailability(id, intervalId)

  @GetMapping("/{id}/check-availability")
  @Operation(summary = "Проверить доступность", description = "Проверяет, полностью ли указанный интервал покрыт доступностью сотрудника. Отсутствие доступности даёт false.")
  @ApiResponses(value = [
    ApiResponse(responseCode = "200", description = "Результат проверки"),
    ApiResponse(responseCode = "400", description = "Некорректная дата, время или идентификатор"),
    ApiResponse(responseCode = "404", description = "Сотрудник не найден"),
    ApiResponse(responseCode = "409", description = "Время окончания не позже начала"),
    ApiResponse(responseCode = "500", description = "Ошибка сервера")
  ])
  fun checkAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
    @Parameter(description = "Дата выполнения", example = "2026-10-23")
    @RequestParam date: LocalDate,
    @Parameter(description = "Время начала", example = "11:00")
    @RequestParam startTime: LocalTime,
    @Parameter(description = "Время окончания", example = "14:00")
    @RequestParam endTime: LocalTime
  ) = AvailabilityCheckResponse(service.isAvailable(id, date, startTime, endTime))
}