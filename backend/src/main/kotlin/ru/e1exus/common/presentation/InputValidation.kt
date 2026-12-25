package ru.e1exus.common.presentation

import ru.e1exus.common.domain.InvalidInputException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

fun validateInput(condition: Boolean, message: String) {
  if (!condition) throw InvalidInputException(message)
}

internal fun requireFutureStart(date: LocalDate, start: LocalTime) {
  validateInput(date.atTime(start).isAfter(LocalDateTime.now()), "Это время уже прошло. Выберите более позднее начало.")
}

internal fun validateDeadline(deadline: LocalDate?) {
  validateInput(deadline == null || deadline >= LocalDate.now(), "Срок не может быть в прошлом.")
}
