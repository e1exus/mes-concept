package ru.e1exus.planning.presentation

import org.springframework.format.annotation.DateTimeFormat
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireEmployee
import ru.e1exus.access.requirePlanning
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.planning.application.AvailabilityPlanning
import ru.e1exus.planning.application.PlanningService
import java.time.LocalDate
import java.time.LocalTime

data class MoveExecutionRequest(
  val date: LocalDate,
  val startTime: LocalTime,
  val endTime: LocalTime,
  val participantIds: List<Long>,
  val reason: String,
)

@RestController
class PlanController(private val planning: PlanningService, private val availability: AvailabilityPlanning) {
  @GetMapping("/api/plan")
  fun plan(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate, @RequestParam(required = false) employeeId: Long?) = planning.day(date, employeeId)

  @GetMapping("/api/plan/employees")
  fun employees(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) startTime: LocalTime, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) endTime: LocalTime) = availability.candidates(date, startTime, endTime)

  @PostMapping("/api/executions/{id}/move")
  fun move(@PathVariable id: Long, @RequestBody request: MoveExecutionRequest) = currentAccount().let { actor ->
    actor.requirePlanning()
    validateInput(request.reason.isNotBlank(), "Укажите причину переноса")
    validateInput(request.participantIds.isNotEmpty() && request.participantIds.all { it > 0 }, "Укажите участников")
    planning.move(id, actor.requireEmployee(), request.date, request.startTime, request.endTime, request.participantIds, request.reason)
      .asAccount(actor)
  }
}
