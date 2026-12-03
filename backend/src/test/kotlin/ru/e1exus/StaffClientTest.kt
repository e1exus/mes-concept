package ru.e1exus

import io.grpc.ManagedChannelBuilder
import io.grpc.ServerBuilder
import io.grpc.Status
import kotlinx.coroutines.delay
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import ru.e1exus.common.presentation.UpstreamException
import ru.e1exus.employee.infrastructure.StaffClient
import ru.e1exus.staff.rpc.EmployeeId
import ru.e1exus.staff.rpc.EmployeeName
import ru.e1exus.staff.rpc.EmployeeRecord
import ru.e1exus.staff.rpc.StaffGrpcKt
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

class StaffClientTest {
  @Test
  fun `retry a read but never repeat a rejected write`() {
    val reads = AtomicInteger()
    val writes = AtomicInteger()
    withStaff(object : StaffGrpcKt.StaffCoroutineImplBase() {
      override suspend fun getEmployee(request: EmployeeId): EmployeeRecord {
        if (reads.incrementAndGet() == 1) throw Status.UNAVAILABLE.asException()
        return EmployeeRecord.newBuilder().setId(request.employeeId).build()
      }

      override suspend fun createEmployee(request: EmployeeName): EmployeeRecord {
        writes.incrementAndGet()
        throw Status.UNAVAILABLE.asException()
      }
    }) { staff ->
      assertEquals(42L, staff.get(42).block(Duration.ofSeconds(5))?.id)
      assertEquals(2, reads.get())
      val error = assertThrows(UpstreamException::class.java) { staff.create("Иван").block(Duration.ofSeconds(5)) }
      assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.status)
      assertEquals(1, writes.get())
    }
  }

  @Test
  fun `slow staff call has a deadline`() {
    withStaff(object : StaffGrpcKt.StaffCoroutineImplBase() {
      override suspend fun getEmployee(request: EmployeeId): EmployeeRecord {
        delay(10_000)
        return EmployeeRecord.getDefaultInstance()
      }
    }) { staff ->
      val error = assertThrows(UpstreamException::class.java) { staff.get(42).block(Duration.ofSeconds(6)) }
      assertEquals(HttpStatus.GATEWAY_TIMEOUT, error.status)
    }
  }

  private fun withStaff(service: StaffGrpcKt.StaffCoroutineImplBase, test: (StaffClient) -> Unit) {
    val server = ServerBuilder.forPort(0).addService(service).build().start()
    val channel = ManagedChannelBuilder.forAddress("localhost", server.port).usePlaintext().build()
    try {
      test(StaffClient(channel))
    } finally {
      channel.shutdownNow()
      server.shutdownNow()
    }
  }
}
