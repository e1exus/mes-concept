package ru.e1exus

import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.r2dbc.core.DatabaseClient
import reactor.core.publisher.Mono
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.infrastructure.column
import ru.e1exus.employee.infrastructure.StaffClient
import ru.e1exus.history.application.HistoryService
import ru.e1exus.order.application.OrderLifecycleService
import ru.e1exus.order.application.OrderService
import ru.e1exus.order.domain.OrderStatus
import ru.e1exus.planning.application.ExecutionResultService
import ru.e1exus.planning.application.PlanningService
import ru.e1exus.planning.domain.ExecutionStatus
import ru.e1exus.planning.domain.ResultType
import ru.e1exus.staff.STAFF_EVENTS
import ru.e1exus.staff.rpc.StaffEvent
import ru.e1exus.work.application.WorkService
import ru.e1exus.work.domain.WorkStatus
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProductionIntegrationTest @Autowired constructor(
  private val orders: OrderService,
  private val works: WorkService,
  private val employees: StaffClient,
  private val planning: PlanningService,
  private val results: ExecutionResultService,
  private val lifecycle: OrderLifecycleService,
  private val history: HistoryService,
  private val db: DatabaseClient,
  private val kafka: KafkaTemplate<String, ByteArray>,
  @param:LocalServerPort private val port: Int,
) {
  private val http = HttpClient.newHttpClient()
  private val json = JsonMapper.builder().build()

  private fun <T : Any> Mono<T>.await(): T = requireNotNull(block(Duration.ofSeconds(10)))

  private val date: LocalDate
    get() = LocalDate.now().plusDays(7)

  private val start = LocalTime.of(10, 0)
  private val end = LocalTime.of(12, 0)

  private fun createOrder() = orders.create(
    "Тест",
    "Тестовая лодка",
    "Стандартная комплектация",
    null,
    date.plusDays(30),
  ).await()

  private fun createWork(orderId: Long, minParticipants: Int = 1) = works.create(
    orderId,
    "Сборка",
    "Сборка корпуса",
    null,
    date.plusDays(20),
    minParticipants,
  ).await()

  private fun createAvailableEmployee(name: String): Long {
    val employee = employees.create(name).await()

    employees.addAvailability(
      employee.id,
      date,
      LocalTime.of(9, 0),
      LocalTime.of(18, 0),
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
      listOf(ivan, anna),
    ).await()

    assertEquals(ExecutionStatus.PROPOSED, execution.execution.status)

    assertEquals(
      true,
      execution.participants.find { it.employeeId == ivan }?.accepted,
    )

    assertEquals(
      null,
      execution.participants.find { it.employeeId == anna }?.accepted,
    )

    val agreed = planning.respond(
      execution.execution.id,
      anna,
      true,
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
        listOf(ivan, anna),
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
      listOf(ivan),
    ).await()

    assertEquals(ExecutionStatus.AGREED, execution.execution.status)

    val interval = employees.listAvailability(ivan).await().first()

    employees.updateAvailability(
      ivan,
      interval.id,
      date,
      LocalTime.of(13, 0),
      LocalTime.of(18, 0),
    ).await()

    await().atMost(Duration.ofSeconds(15)).untilAsserted {
      assertEquals(ExecutionStatus.CANCELLED, planning.get(execution.execution.id).await().execution.status)
    }

    val event = db.sql(
      """
      SELECT staff_event_id, event_type, details, created_at FROM event_log
      WHERE event_type = 'AVAILABILITY_UPDATED' AND details LIKE :details
      ORDER BY id DESC LIMIT 1
      """.trimIndent(),
    ).bind("details", "Изменена доступность сотрудника $ivan:%")
      .map {
        StaffEvent.newBuilder()
          .setId(it.column("staff_event_id")).setEmployeeId(ivan).setType(it.column("event_type"))
          .setDetails(it.column("details")).setOccurredAt(it.column<OffsetDateTime>("created_at").toString())
          .build()
      }.one().await()

    kafka.send(STAFF_EVENTS, ivan.toString(), event.toByteArray()).get(10, TimeUnit.SECONDS)
    val marker = UUID.randomUUID().toString()
    employees.create(marker).await()
    await().atMost(Duration.ofSeconds(15)).untilAsserted {
      assertEquals(1L, eventCount("Создан сотрудник: $marker"))
    }
    assertEquals(1L, eventCount(event.details))
    assertEquals(1, history.getOrderHistory(order.id).collectList().await().count { it.eventType == "EXECUTION_CANCELLED" })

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
      listOf(ivan),
    ).await()

    results.submit(
      execution.execution.id,
      ivan,
      ResultType.WORKED,
      "Собрали каркас корпуса",
      null,
    ).await()

    assertEquals(WorkStatus.IN_PROGRESS, works.get(work.id).await().status)
    assertEquals(OrderStatus.ACTIVE, orders.get(order.id).await().status)

    assertThrows(ConflictException::class.java) {
      results.submit(
        execution.execution.id,
        ivan,
        ResultType.COMPLETED,
        null,
        null,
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
      listOf(ivan),
    ).await()

    results.submit(
      execution.execution.id,
      ivan,
      ResultType.COMPLETED,
      "Корпус готов",
      null,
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
      "Клиент отказался",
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
      employees.isAvailable(ivan.id, date, start, end).await(),
    )

    assertThrows(ConflictException::class.java) {
      planning.propose(
        work.id,
        ivan.id,
        date,
        start,
        end,
        listOf(ivan.id),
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
      "POST",
      "/api/orders",
      400,
      "source",
      """{"source":" ","boatModel":"Лодка","configuration":"Стандарт","deadline":"$date"}""",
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
      "PUT",
      "/api/orders/${order.id}",
      409,
      "Для изменения срока укажите причину",
      """{"configuration":"Стандарт","deadline":"$date"}""",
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
      "POST",
      "/api/executions/$executionId/result",
      409,
      "Для результата WORKED нужен отчёт",
      """{"employeeId":$employeeId,"result":"WORKED"}""",
    )
    assertEquals(WorkStatus.NOT_STARTED, works.get(work.id).await().status)
  }

  @Test
  fun `REST scenario completes order across both services`() {
    val orderId = request(
      "POST",
      "/api/orders",
      201,
      """{"source":"Сайт","boatModel":"Лодка","configuration":"Стандарт","deadline":"${date.plusDays(30)}"}""",
    ).get("id").asLong()
    val workId = request(
      "POST",
      "/api/orders/$orderId/works",
      201,
      """{"stage":"Сборка","title":"Корпус","minParticipants":1}""",
    ).get("id").asLong()
    val employeeId = request("POST", "/api/employees", 201, """{"name":"Иван"}""").get("id").asLong()
    val proposal = """{"creatorId":$employeeId,"date":"$date","startTime":"$start","endTime":"$end","participantIds":[$employeeId]}"""
    val sessions = "/api/works/$workId/executions"

    assertError("POST", sessions, 409, "недоступен", proposal)
    assertTrue(request("GET", sessions, 200).isEmpty)
    request(
      "POST",
      "/api/employees/$employeeId/availability",
      201,
      """{"date":"$date","startTime":"09:00","endTime":"18:00"}""",
    )

    val execution = request("POST", sessions, 201, proposal).get("execution")
    assertEquals("AGREED", execution.get("status").asString())
    val executionId = execution.get("id").asLong()
    request("POST", "/api/executions/$executionId/result", 201, """{"employeeId":$employeeId,"result":"COMPLETED"}""")
    assertError("POST", "/api/orders/$orderId/complete", 409, "не подтвердил приёмку")
    request("POST", "/api/orders/$orderId/accept", 200)
    assertEquals("COMPLETED", request("POST", "/api/orders/$orderId/complete", 200).get("status").asString())
  }

  private fun eventCount(details: String): Long = db.sql("SELECT count(*) AS total FROM event_log WHERE details = :details")
    .bind("details", details).map { it.column<Long>("total") }.one().await()

  private fun assertError(method: String, path: String, status: Int, message: String, body: String = "") {
    assertTrue(request(method, path, status, body).get("message").asString().contains(message))
  }

  private fun request(method: String, path: String, status: Int, body: String = ""): tools.jackson.databind.JsonNode {
    val request = HttpRequest.newBuilder(URI.create("http://localhost:$port$path"))
      .header("Content-Type", "application/json")
      .timeout(Duration.ofSeconds(10))
      .method(method, HttpRequest.BodyPublishers.ofString(body))
      .build()
    val response = http.send(request, HttpResponse.BodyHandlers.ofString())
    assertEquals(status, response.statusCode(), response.body())
    return json.readTree(response.body())
  }
}
