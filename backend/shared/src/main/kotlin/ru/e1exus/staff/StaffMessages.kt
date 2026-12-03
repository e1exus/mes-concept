package ru.e1exus.staff

import ru.e1exus.staff.rpc.TimeWindow
import java.time.LocalDate
import java.time.LocalTime

const val STAFF_EVENTS = "staff-events"

fun timeWindow(date: LocalDate, start: LocalTime, end: LocalTime): TimeWindow = TimeWindow.newBuilder().setDate(date.toString()).setStart(start.toString()).setEnd(end.toString()).build()
