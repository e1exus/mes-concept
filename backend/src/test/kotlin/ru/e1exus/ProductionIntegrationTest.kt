package ru.e1exus

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import reactor.core.publisher.Mono
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.employee.application.EmployeeService
import ru.e1exus.history.application.HistoryService
import ru.e1exus.order.application.OrderLifecycleService
import ru.e1exus.order.application.OrderService
import ru.e1exus.order.domain.OrderStatus
import ru.e1exus.planning.application.ExecutionResultService
import ru.e1exus.planning.application.PlanningService
import ru.e1exus.planning.domain.ExecutionStatus
import ru.e1exus.planning.domain.ResultType
import ru.e1exus.work.application.WorkService
import ru.e1exus.work.domain.WorkStatus
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProductionIntegrationTest @Autowired constructor(
  private val orders: OrderService,
  private val works: WorkService,
  private val employees: EmployeeService,
  private val planning: PlanningService,
  private val results: ExecutionResultService,
  private val lifecycle: OrderLifecycleService,
  private val history: HistoryService,
  @param:LocalServerPort private val port: Int
) {
  private val http = HttpClient.newHttpClient()

  private fun <T : Any> Mono<T>.await(): T = requireNotNull(block(Duration.ofSeconds(10)))

  private val date: LocalDate
    get() = LocalDate.now().plusDays(7)

  private val start = LocalTime.of(10, 0)
  private val end = LocalTime.of(12, 0)

  private fun createOrder() =
    orders.create(
      "Тест",
      "Тестовая лодка",
      "Стандартная комплектация",
      null,
      date.plusDays(30)
    ).await()

  private fun createWork(orderId: Long, minParticipants: Int = 1) =
    works.create(
      orderId,
      "Сборка",
      "Сборка корпуса",
      null,
      date.plusDays(20),
      minParticipants
    ).await()

  private fun createAvailableEmployee(name: String): Long {
    val employee = employees.create(name).await()

    employees.addAvailability(
      employee.id,
      date,
      LocalTime.of(9, 0),
      LocalTime.of(18, 0)
    ).await()

    return employee.id
  }

  @Test
  fun `first work changes order status`() {
    val order = createOrder()

    assertEquals(OrderStatus.REGISTERED, order.status)

    val work = createWork(order.id)

    assertEquals(WorkStatus.NOT_STARTED, work.status)
    assertEquals(OrderStatus.NOT_STARTED, orders.get(order.id).await().status)
  }

  @Test
  fun `invitation requires consent and conflicts are rejected`() {
    val order = createOrder()
    val work = createWork(order.id, 2)

    val ivan = createAvailableEmployee("Иван")
    val anna = createAvailableEmployee("Анна")

    val execution = planning.propose(
      work.id,
      ivan,
      date,
      start,
      end,
      listOf(ivan, anna)
    ).await()

    assertEquals(ExecutionStatus.PROPOSED, execution.execution.status)

    assertEquals(
      true,
      execution.participants.find { it.employeeId == ivan }?.accepted
    )

    assertEquals(
      null,
      execution.participants.find { it.employeeId == anna }?.accepted
    )

    val agreed = planning.respond(
      execution.execution.id,
      anna,
      true
    ).await()

    assertEquals(ExecutionStatus.AGREED, agreed.execution.status)
    assertEquals(WorkStatus.NOT_STARTED, works.get(work.id).await().status)

    assertThrows(ConflictException::class.java) {
      planning.propose(
        work.id,
        ivan,
        date,
        LocalTime.of(11, 0),
        LocalTime.of(13, 0),
        listOf(ivan, anna)
      ).await()
    }
  }

  @Test
  fun `availability change cancels agreed execution`() {
    val order = createOrder()
    val work = createWork(order.id)
    val ivan = createAvailableEmployee("Иван")

    val execution = planning.propose(
      work.id,
      ivan,
      date,
      start,
      end,
      listOf(ivan)
    ).await()

    assertEquals(ExecutionStatus.AGREED, execution.execution.status)

    val interval = employees.listAvailability(ivan).collectList().await().first()

    employees.updateAvailability(
      ivan,
      interval.id,
      date,
      LocalTime.of(13, 0),
      LocalTime.of(18, 0)
    ).await()

    assertEquals(
      ExecutionStatus.CANCELLED,
      planning.get(execution.execution.id).await().execution.status
    )

    assertEquals(WorkStatus.NOT_STARTED, works.get(work.id).await().status)
  }

  @Test
  fun `result activates order and cannot be submitted twice`() {
    val order = createOrder()
    val work = createWork(order.id)
    val ivan = createAvailableEmployee("Иван")

    val execution = planning.propose(
      work.id,
      ivan,
      date,
      start,
      end,
      listOf(ivan)
    ).await()

    results.submit(
      execution.execution.id,
      ivan,
      ResultType.WORKED,
      "Собрали каркас корпуса",
      null
    ).await()

    assertEquals(WorkStatus.IN_PROGRESS, works.get(work.id).await().status)
    assertEquals(OrderStatus.ACTIVE, orders.get(order.id).await().status)

    assertThrows(ConflictException::class.java) {
      results.submit(
        execution.execution.id,
        ivan,
        ResultType.COMPLETED,
        null,
        null
      ).await()
    }

    assertNotNull(results.get(execution.execution.id).await())
  }

  @Test
  fun `completed work and acceptance allow order completion`() {
    val order = createOrder()
    val work = createWork(order.id)
    val ivan = createAvailableEmployee("Иван")

    val execution = planning.propose(
      work.id,
      ivan,
      date,
      start,
      end,
      listOf(ivan)
    ).await()

    results.submit(
      execution.execution.id,
      ivan,
      ResultType.COMPLETED,
      "Корпус готов",
      null
    ).await()

    assertEquals(WorkStatus.COMPLETED, works.get(work.id).await().status)
    assertEquals(OrderStatus.ACTIVE, orders.get(order.id).await().status)

    assertThrows(ConflictException::class.java) {
      lifecycle.complete(order.id).await()
    }

    lifecycle.accept(order.id).await()

    val completed = lifecycle.complete(order.id).await()

    assertTrue(completed.customerAccepted)
    assertEquals(OrderStatus.COMPLETED, completed.status)

    val events = history.getOrderHistory(order.id).collectList().await()

    assertTrue(events.any { it.eventType == "ORDER_CREATED" })
    assertTrue(events.any { it.eventType == "EXECUTION_RESULT" })
    assertTrue(events.any { it.eventType == "ORDER_COMPLETED" })
  }

  @Test
  fun `cancel order cancels unfinished work`() {
    val order = createOrder()
    val work = createWork(order.id)

    val cancelled = lifecycle.cancel(
      order.id,
      "Клиент отказался"
    ).await()

    assertEquals(OrderStatus.CANCELLED, cancelled.status)
    assertEquals("Клиент отказался", cancelled.cancelReason)
    assertEquals(WorkStatus.CANCELLED, works.get(work.id).await().status)

    assertThrows(ConflictException::class.java) {
      lifecycle.cancel(order.id, "Повторная отмена").await()
    }
  }

  @Test
  fun `employee outside availability cannot join execution`() {
    val order = createOrder()
    val work = createWork(order.id)
    val ivan = employees.create("Иван").await()

    assertFalse(
      employees.isAvailable(ivan.id, date, start, end).await()
    )

    assertThrows(ConflictException::class.java) {
      planning.propose(
        work.id,
        ivan.id,
        date,
        start,
        end,
        listOf(ivan.id)
      ).await()
    }
  }

  @Test
  fun `malformed JSON returns 400`() {
    assertError("POST", "/api/orders", 400, "Некорректный JSON", "{")
  }

  @Test
  fun `blank source returns 400`() {
    assertError(
      "POST", "/api/orders", 400, "source",
      """{"source":" ","boatModel":"Лодка","configuration":"Стандарт","deadline":"$date"}"""
    )
  }

  @Test
  fun `missing order returns 404`() {
    assertError("GET", "/api/orders/0", 404, "Заказ не найден")
  }

  @Test
  fun `changing deadline without reason returns 409`() {
    val order = createOrder()
    assertError(
      "PUT", "/api/orders/${order.id}", 409, "Для изменения срока укажите причину",
      """{"configuration":"Стандарт","deadline":"$date"}"""
    )
    assertEquals(order.deadline, orders.get(order.id).await().deadline)
  }

  @Test
  fun `worked result without report returns 409`() {
    val order = createOrder()
    val work = createWork(order.id)
    val employeeId = createAvailableEmployee("Иван")
    val executionId = planning.propose(work.id, employeeId, date, start, end, listOf(employeeId)).await().execution.id

    assertError(
      "POST", "/api/executions/$executionId/result", 409, "Для результата WORKED нужен отчёт",
      """{"employeeId":$employeeId,"result":"WORKED"}"""
    )
    assertEquals(WorkStatus.NOT_STARTED, works.get(work.id).await().status)
  }

  private fun assertError(method: String, path: String, status: Int, message: String, body: String = "") {
    val request = HttpRequest.newBuilder(URI.create("http://localhost:$port$path"))
      .header("Content-Type", "application/json")
      .timeout(Duration.ofSeconds(10))
      .method(method, HttpRequest.BodyPublishers.ofString(body))
      .build()
    val response = http.send(request, HttpResponse.BodyHandlers.ofString())
    assertEquals(status, response.statusCode(), response.body())
    assertTrue(response.body().contains(message), response.body())
  }
}
