package ru.e1exus.common.presentation

import ru.e1exus.common.domain.InvalidInputException

fun validateInput(condition: Boolean, message: String) {
  if (!condition) throw InvalidInputException(message)
}
