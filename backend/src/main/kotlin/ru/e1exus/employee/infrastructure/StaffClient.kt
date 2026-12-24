package ru.e1exus.employee.infrastructure

import com.google.protobuf.Empty
import io.grpc.Deadline
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.delay
import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.reactor.mono
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import ru.e1exus.common.application.actor
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.InvalidInputException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.common.presentation.UpstreamException
import ru.e1exus.employee.domain.Availability
import ru.e1exus.employee.domain.Employee
import ru.e1exus.staff.rpc.AvailabilityChange
import ru.e1exus.staff.rpc.AvailabilityCheck
import ru.e1exus.staff.rpc.AvailabilityKey
import ru.e1exus.staff.rpc.AvailabilityRecord
import ru.e1exus.staff.rpc.EmployeeId
import ru.e1exus.staff.rpc.EmployeeName
import ru.e1exus.staff.rpc.EmployeeRecord
import ru.e1exus.staff.rpc.StaffGrpcKt
import ru.e1exus.staff.timeWindow
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

@Configuration
class StaffChannelConfig {
  @Bean(destroyMethod = "shutdown")
  fun staffChannel(@Value("\${staff.address:localhost:9090}") address: String): ManagedChannel = ManagedChannelBuilder.forTarget(address).usePlaintext().build()
}

@Component
class StaffClient(channel: ManagedChannel) {
  private val staff = StaffGrpcKt.StaffCoroutineStub(channel)

  fun create(name: String) = call(read = false) {
    createEmployee(EmployeeName.newBuilder().setName(name).setActorId(actorId()).build()).toEmployee()
  }

  fun get(id: Long) = call { getEmployee(employeeId(id)).toEmployee() }

  fun list() = call { listEmployees(Empty.getDefaultInstance()).employeesList.map(EmployeeRecord::toEmployee) }

  fun addAvailability(id: Long, date: LocalDate, start: LocalTime, end: LocalTime) = call(read = false) {
    addAvailability(change(id, 0, date, start, end, actorId())).toAvailability()
  }

  fun listAvailability(id: Long) = call { listAvailability(employeeId(id)).intervalsList.map(AvailabilityRecord::toAvailability) }

  fun updateAvailability(id: Long, intervalId: Long, date: LocalDate, start: LocalTime, end: LocalTime) = call(read = false) {
    updateAvailability(change(id, intervalId, date, start, end, actorId())).toAvailability()
  }

  fun deleteAvailability(id: Long, intervalId: Long) = call(read = false) { deleteAvailability(key(id, intervalId, actorId())) }.then()

  fun isAvailable(id: Long, date: LocalDate, start: LocalTime, end: LocalTime) = unavailable(listOf(id), date, start, end).map { it.isEmpty() }

  fun unavailable(ids: List<Long>, date: LocalDate, start: LocalTime, end: LocalTime, creatorId: Long = 0) = call {
    checkAvailability(
      AvailabilityCheck.newBuilder().addAllEmployeeIds(ids).setCreatorId(creatorId).setWindow(timeWindow(date, start, end)).build(),
    ).unavailableEmployeeIdsList
  }

  private fun <T : Any> call(read: Boolean = true, operation: suspend StaffGrpcKt.StaffCoroutineStub.() -> T) = mono {
    val stub = staff.withDeadline(Deadline.after(4, TimeUnit.SECONDS))
    try {
      stub.operation()
    } catch (e: StatusException) {
      if (!read || e.status.code != Status.Code.UNAVAILABLE) throw e.toApiError()
      delay(100)
      try {
        stub.operation()
      } catch (failure: StatusException) {
        throw failure.toApiError()
      }
    }
  }

  private fun StatusException.toApiError(): RuntimeException = when (status.code) {
    Status.Code.INVALID_ARGUMENT -> InvalidInputException(status.description ?: "Некорректные данные сотрудника")
    Status.Code.NOT_FOUND -> NotFoundException(status.description ?: "Сотрудник или интервал не найден")
    Status.Code.FAILED_PRECONDITION, Status.Code.ALREADY_EXISTS -> ConflictException(status.description ?: "Операция невозможна")
    Status.Code.UNAVAILABLE, Status.Code.RESOURCE_EXHAUSTED ->
      UpstreamException(HttpStatus.SERVICE_UNAVAILABLE, "Сервис сотрудников временно недоступен", this)
    Status.Code.DEADLINE_EXCEEDED ->
      UpstreamException(HttpStatus.GATEWAY_TIMEOUT, "Сервис сотрудников не ответил вовремя", this)
    else -> UpstreamException(HttpStatus.BAD_GATEWAY, "Ошибка сервиса сотрудников", this)
  }
}

private fun employeeId(id: Long): EmployeeId = EmployeeId.newBuilder().setEmployeeId(id).build()

private fun key(id: Long, intervalId: Long, actorId: Long): AvailabilityKey = AvailabilityKey.newBuilder().setEmployeeId(id).setIntervalId(intervalId).setActorId(actorId).build()

private fun change(id: Long, intervalId: Long, date: LocalDate, start: LocalTime, end: LocalTime, actorId: Long): AvailabilityChange = AvailabilityChange.newBuilder().setKey(key(id, intervalId, actorId)).setWindow(timeWindow(date, start, end)).build()

private fun EmployeeRecord.toEmployee() = Employee(id, name)

private fun AvailabilityRecord.toAvailability() = Availability(key.intervalId, key.employeeId, LocalDate.parse(window.date), LocalTime.parse(window.start), LocalTime.parse(window.end))

private suspend fun actorId(): Long = coroutineContext[ReactorContext]?.context?.actor()?.id ?: 0L
