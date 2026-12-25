package ru.e1exus.employee.presentation

import com.google.protobuf.Empty
import io.grpc.Status
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.stereotype.Service
import reactor.core.publisher.Mono
import ru.e1exus.common.application.withActor
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.InvalidInputException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.employee.application.EmployeeService
import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import ru.e1exus.staff.rpc.AvailabilityChange
import ru.e1exus.staff.rpc.AvailabilityCheck
import ru.e1exus.staff.rpc.AvailabilityChecks
import ru.e1exus.staff.rpc.AvailabilityKey
import ru.e1exus.staff.rpc.AvailabilityList
import ru.e1exus.staff.rpc.AvailabilityRecord
import ru.e1exus.staff.rpc.EmployeeId
import ru.e1exus.staff.rpc.EmployeeList
import ru.e1exus.staff.rpc.EmployeeName
import ru.e1exus.staff.rpc.EmployeeRecord
import ru.e1exus.staff.rpc.StaffGrpcKt
import ru.e1exus.staff.rpc.TimeWindow
import ru.e1exus.staff.timeWindow
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException

@Service
class StaffGrpcService(private val employees: EmployeeService) : StaffGrpcKt.StaffCoroutineImplBase() {
  override suspend fun createEmployee(request: EmployeeName) = call { employees.create(request.name).actor(request.actorId).awaitSingle().toRecord() }

  override suspend fun getEmployee(request: EmployeeId) = call { employees.get(request.employeeId).awaitSingle().toRecord() }

  override suspend fun listEmployees(request: Empty) = call {
    EmployeeList.newBuilder().addAllEmployees(employees.list().collectList().awaitSingle().map(Employee::toRecord)).build()
  }

  override suspend fun addAvailability(request: AvailabilityChange) = call {
    val (date, start, end) = request.window.parse()
    employees.addAvailability(request.key.employeeId, date, start, end).actor(request.key.actorId).awaitSingle().toRecord()
  }

  override suspend fun listAvailability(request: EmployeeId) = call {
    AvailabilityList.newBuilder()
      .addAllIntervals(employees.listAvailability(request.employeeId).collectList().awaitSingle().map(Availability::toRecord))
      .build()
  }

  override suspend fun updateAvailability(request: AvailabilityChange) = call {
    val (date, start, end) = request.window.parse()
    employees.updateAvailability(request.key.employeeId, request.key.intervalId, date, start, end).actor(request.key.actorId).awaitSingle().toRecord()
  }

  override suspend fun deleteAvailability(request: AvailabilityKey) = call {
    employees.deleteAvailability(request.employeeId, request.intervalId).actor(request.actorId).awaitSingleOrNull()
    Empty.getDefaultInstance()
  }

  override suspend fun checkAvailability(request: AvailabilityCheck) = call {
    val (date, start, end) = request.window.parse()
    val unavailable = employees.checkAvailability(request.creatorId, request.employeeIdsList, date, start, end).awaitSingle()
    AvailabilityChecks.newBuilder().addAllUnavailableEmployeeIds(unavailable).build()
  }

  private suspend fun <T> call(block: suspend () -> T): T = try {
    block()
  } catch (e: NotFoundException) {
    throw Status.NOT_FOUND.withDescription(e.message).asException()
  } catch (e: ConflictException) {
    throw Status.FAILED_PRECONDITION.withDescription(e.message).asException()
  } catch (e: InvalidInputException) {
    throw Status.INVALID_ARGUMENT.withDescription(e.message).asException()
  } catch (_: DateTimeParseException) {
    throw Status.INVALID_ARGUMENT.withDescription("Некорректная дата или время").asException()
  }
}

private fun Employee.toRecord(): EmployeeRecord = EmployeeRecord.newBuilder().setId(id).setName(name).build()

private fun Availability.toRecord(): AvailabilityRecord = AvailabilityRecord.newBuilder()
  .setKey(AvailabilityKey.newBuilder().setEmployeeId(employeeId).setIntervalId(id))
  .setWindow(timeWindow(date, startTime, endTime))
  .build()

private fun TimeWindow.parse() = Triple(LocalDate.parse(date), LocalTime.parse(start), LocalTime.parse(end))

private fun <T : Any> Mono<T>.actor(id: Long) = if (id > 0) withActor(id) else this
