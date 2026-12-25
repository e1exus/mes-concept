package ru.e1exus.employee.presentation

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireAdmin
import ru.e1exus.access.requireEmployee
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.employee.domain.Employee
import ru.e1exus.employee.infrastructure.StaffClient
import ru.e1exus.planning.application.AvailabilityConflict
import ru.e1exus.planning.application.AvailabilityPlanning
import ru.e1exus.common.presentation.requireFutureStart
import java.time.LocalDate
import java.time.LocalTime

data class CreateEmployeeRequest(
  @field:Schema(description = "Имя сотрудника", example = "Иван Петров")
  val name: String,
)

data class AvailabilityRequest(
  @field:Schema(description = "Дата доступности", example = "2026-10-23")
  val date: LocalDate,

  @field:Schema(description = "Начало интервала", example = "09:00")
  val startTime: LocalTime,

  @field:Schema(description = "Конец интервала", example = "17:00")
  val endTime: LocalTime,
)

data class AvailabilityCheckResponse(
  @field:Schema(description = "Доступен ли сотрудник на протяжении всего интервала")
  val available: Boolean,
)

@RestController
@RequestMapping("/api/employees")
@ApiResponses(
  value = [
    ApiResponse(responseCode = "502", description = "Ошибка сервиса сотрудников"),
    ApiResponse(responseCode = "503", description = "Сервис сотрудников недоступен"),
    ApiResponse(responseCode = "504", description = "Истёк дедлайн вызова сервиса сотрудников"),
  ],
)
@Tag(name = "Сотрудники", description = "Сотрудники и интервалы их доступности")
class EmployeeController(
  private val service: StaffClient,
  private val planning: AvailabilityPlanning,
) {

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Создать сотрудника", description = "Добавляет сотрудника для участия в производственных работах.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "201", description = "Сотрудник создан"),
      ApiResponse(responseCode = "400", description = "Не указано имя или неверный JSON"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun create(@RequestBody request: CreateEmployeeRequest): Mono<Employee> {
    validateInput(request.name.isNotBlank() && request.name.length <= 200, "name: укажите имя сотрудника до 200 символов")
    val actor = currentAccount()
    actor.requireAdmin()
    return service.create(request.name).asAccount(actor)
  }

  @GetMapping
  @Operation(summary = "Получить сотрудников")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Список сотрудников"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun list() = service.list()

  @GetMapping("/{id}")
  @Operation(summary = "Получить сотрудника")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Сотрудник найден"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Сотрудник не найден"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun get(
    @Parameter(description = "Идентификатор сотрудника", example = "1")
    @PathVariable id: Long,
  ) = service.get(id)

  @PostMapping("/{id}/availability")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Добавить доступность", description = "Сохраняет интервал, когда сотрудник может работать. Пересечения запрещены.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "201", description = "Интервал добавлен"),
      ApiResponse(responseCode = "400", description = "Не указана дата, время или неверный JSON"),
      ApiResponse(responseCode = "404", description = "Сотрудник не найден"),
      ApiResponse(responseCode = "409", description = "Некорректный или пересекающийся интервал"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun addAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
    @RequestBody request: AvailabilityRequest,
  ) = currentAccount().let { actor ->
    actor.requireEmployee(id)
    requireFutureStart(request.date, request.startTime)
    service.addAvailability(id, request.date, request.startTime, request.endTime).asAccount(actor)
  }

  @GetMapping("/{id}/availability")
  @Operation(summary = "Получить доступность", description = "Возвращает сохранённые интервалы сотрудника.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Интервалы получены"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Сотрудник не найден"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun listAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
  ) = service.listAvailability(id)

  @PutMapping("/{id}/availability/{intervalId}")
  @Operation(
    summary = "Изменить доступность",
    description = "Обновляет интервал и возвращает затронутые сессии с вариантами перепланирования.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Интервал изменён"),
      ApiResponse(responseCode = "400", description = "Некорректные параметры или JSON"),
      ApiResponse(responseCode = "404", description = "Сотрудник или интервал не найден"),
      ApiResponse(responseCode = "409", description = "Некорректный или пересекающийся интервал"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun updateAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
    @Parameter(description = "Идентификатор интервала")
    @PathVariable intervalId: Long,
    @RequestBody request: AvailabilityRequest,
  ) = currentAccount().let { actor ->
    actor.requireEmployee(id)
    planning.update(id, intervalId, request.date, request.startTime, request.endTime).map { (interval, conflicts) ->
      AvailabilityUpdateResponse(interval.id, interval.employeeId, interval.date, interval.startTime, interval.endTime, conflicts)
    }.asAccount(actor)
  }

  @DeleteMapping("/{id}/availability/{intervalId}")
  @Operation(
    summary = "Удалить доступность",
    description = "Удаляет интервал и возвращает затронутые сессии с вариантами перепланирования.",
  )
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Интервал удалён, возвращены затронутые сессии"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Сотрудник или интервал не найден"),
      ApiResponse(responseCode = "500", description = "Ошибка при сохранении доступности или отмене связанных выполнений"),
    ],
  )
  fun deleteAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
    @Parameter(description = "Идентификатор интервала")
    @PathVariable intervalId: Long,
  ) = currentAccount().let { actor ->
    actor.requireEmployee(id)
    planning.delete(id, intervalId).asAccount(actor)
  }

  @GetMapping("/{id}/check-availability")
  @Operation(summary = "Проверить доступность", description = "Проверяет, полностью ли указанный интервал покрыт доступностью сотрудника. Отсутствие доступности даёт false.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Результат проверки"),
      ApiResponse(responseCode = "400", description = "Некорректная дата, время или идентификатор"),
      ApiResponse(responseCode = "404", description = "Сотрудник не найден"),
      ApiResponse(responseCode = "409", description = "Время окончания не позже начала"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun checkAvailability(
    @Parameter(description = "Идентификатор сотрудника")
    @PathVariable id: Long,
    @Parameter(description = "Дата выполнения", example = "2026-10-23")
    @RequestParam
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate,
    @Parameter(description = "Время начала", example = "11:00")
    @RequestParam
    @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) startTime: LocalTime,
    @Parameter(description = "Время окончания", example = "14:00")
    @RequestParam
    @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) endTime: LocalTime,
  ) = service.isAvailable(id, date, startTime, endTime).map(::AvailabilityCheckResponse)
}

data class AvailabilityUpdateResponse(
  val id: Long,
  val employeeId: Long,
  val date: LocalDate,
  val startTime: LocalTime,
  val endTime: LocalTime,
  val conflicts: List<AvailabilityConflict>,
)
