package ru.e1exus.employee.domain

import java.time.LocalDate
import java.time.LocalTime

data class Employee(
  val id: Long,
  val name: String,
)

data class Availability(
  val id: Long,
  val employeeId: Long,
  val date: LocalDate,
  val startTime: LocalTime,
  val endTime: LocalTime,
)
