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
import ru.e1exus.access.AccountForm
import ru.e1exus.access.Accounts
import ru.e1exus.access.Role
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.InvalidInputException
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
  private val accounts: Accounts,
  private val orders: OrderService,
  private val works: WorkService,
  private val employees: StaffClient,
  private val planning: PlanningService,
  private val results: ExecutionResultService,
  private val lifecycle: OrderLifecycleService,
  private val history: HistoryService,
  private val notifications: ru.e1exus.notification.Notifications,
  private val db: DatabaseClient,
  private val kafka: KafkaTemplate<String, ByteArray>,
  @param:LocalServerPort private val port: Int,
) {
  private val http = HttpClient.newHttpClient()
  private val json = JsonMapper.builder().build()
  private val admin by lazy { accountToken(Role.ADMIN) }

  private fun accountToken(role: Role = Role.PARTICIPANT, employeeId: Long? = null, plan: Boolean = false, manageOrders: Boolean = false): String {
    val username = UUID.randomUUID().toString()
    val password = "test-password"
    accounts.create(username, password, AccountForm(employeeId = employeeId, role = role, plan = plan, manageOrders = manageOrders)).await()
    return request("POST", "/api/session/login", 200, """{"username":"$username","password":"$password"}""", null)
      .get("accessToken").asString()
  }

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
  fun `past proposals and moves are rejected without cancelling the session`() {
    val work = createWork(createOrder().id)
    val employee = createAvailableEmployee("Иван")
    val participants = listOf(employee)
    val yesterday = LocalDate.now().minusDays(1)
    assertThrows(InvalidInputException::class.java) {
      planning.propose(work.id, employee, yesterday, start, end, participants).await()
    }
    assertThrows(InvalidInputException::class.java) {
      planning.propose(work.id, employee, LocalDate.now(), LocalTime.MIDNIGHT, end, participants).await()
    }
    val id = planning.propose(work.id, employee, date, start, end, participants).await().execution.id
    assertThrows(InvalidInputException::class.java) {
      planning.move(id, employee, yesterday, start, end, participants, "Перенос").await()
    }
    assertEquals(ExecutionStatus.AGREED, planning.get(id).await().execution.status)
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
      accountToken(employeeId = employeeId),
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
    val worker = accountToken(employeeId = employeeId, plan = true)
    val proposal = """{"creatorId":$employeeId,"date":"$date","startTime":"$start","endTime":"$end","participantIds":[$employeeId]}"""
    val sessions = "/api/works/$workId/executions"

    assertError("POST", sessions, 409, "недоступен", proposal, worker)
    assertTrue(request("GET", sessions, 200).isEmpty)
    request(
      "POST",
      "/api/employees/$employeeId/availability",
      201,
      """{"date":"$date","startTime":"09:00","endTime":"18:00"}""",
      worker,
    )

    val execution = request("POST", sessions, 201, proposal, worker).get("execution")
    assertEquals("AGREED", execution.get("status").asString())
    val executionId = execution.get("id").asLong()
    request("POST", "/api/executions/$executionId/result", 201, """{"employeeId":$employeeId,"result":"COMPLETED"}""", worker)
    assertError("POST", "/api/orders/$orderId/complete", 409, "не подтвердил приёмку")
    request("POST", "/api/orders/$orderId/accept", 200)
    assertEquals("COMPLETED", request("POST", "/api/orders/$orderId/complete", 200).get("status").asString())
  }

  @Test
  fun `access rules protect ownership and extended history`() {
    val alice = createAvailableEmployee("Алиса")
    val bob = createAvailableEmployee("Боб")
    val ordinary = accountToken(employeeId = alice)
    val order = createOrder()
    request("GET", "/api/orders", 401, token = null)
    val orderPath = "/api/orders/${order.id}"
    val work = createWork(order.id)
    for (path in listOf("/api/orders", "/api/orders?archived=true", orderPath, "$orderPath/configuration-document", "$orderPath/works", "$orderPath/stages", "$orderPath/history", "$orderPath/notes", "/api/history")) {
      request("GET", path, 403, token = ordinary)
    }
    request("GET", "/api/works/${work.id}", 200, token = ordinary)
    request("GET", "/api/works/${work.id}/history", 200, token = ordinary)
    val manager = accountToken(manageOrders = true)
    request("GET", "/api/orders", 200, token = manager)
    request("GET", orderPath, 200, token = manager)
    request("GET", "/api/history", 200, token = manager)
    request("GET", "/api/history?extended=true", 403, token = manager)
    request("GET", "/api/accounts", 403, token = ordinary)
    request("GET", "/api/history?extended=true", 403, token = ordinary)
    request("GET", "/api/history?extended=true", 200)
    request("GET", "/api/session", 200, token = ordinary).also { assertEquals(alice, it.get("employeeId").asLong()) }
    request("POST", "/api/orders/${order.id}/cancel", 403, """{"reason":"Нет прав"}""", ordinary)
    request("POST", "/api/employees/$bob/availability", 403, """{"date":"$date","startTime":"19:00","endTime":"20:00"}""", ordinary)
    request("POST", "/api/session/logout", 204, token = ordinary)
    request("GET", "/api/session", 401, token = ordinary)
  }

  @Test
  fun `attachment archive readiness notes and feedback cover the order lifecycle`() {
    val order = request(
      "POST",
      "/api/orders",
      201,
      """{"source":"Сайт","boatModel":"М-5","deadline":"$date","document":{"filename":"config.txt","content":"YWJj"}}""",
    )
    val orderId = order.get("id").asLong()
    assertEquals("config.txt", order.get("configurationFilename").asString())
    assertTrue(order.get("suggestPlanning").asBoolean())
    request("PUT", "/api/orders/$orderId", 409, """{"deadline":"$date","boatModel":"Другая модель"}""")
    assertEquals("М-5", request("GET", "/api/orders/$orderId", 200).get("boatModel").asString())
    assertEquals("abc", raw("GET", "/api/orders/$orderId/configuration-document", 200))
    assertError("POST", "/api/orders", 400, "boatModel", """{"source":"Сайт","configuration":"Стандарт","deadline":"$date"}""")
    request("POST", "/api/orders", 400, """{"source":"Сайт","boatModel":"М-5","deadline":"$date"}""")
    assertError("POST", "/api/orders", 400, "deadline", """{"source":"Сайт","boatModel":"М-5","configuration":"Стандарт"}""")
    val note = request("POST", "/api/orders/$orderId/notes", 200, """{"type":"Замечание","title":"Корпус","content":"До"}""")
    val notePath = "/api/orders/$orderId/notes/${note.get("id").asLong()}"
    val work = createWork(orderId)
    assertTrue(request("GET", "/api/orders/$orderId/stages", 200).any { it.get("name").asString() == "Сборка" })
    val open = createWork(orderId)
    val employee = createAvailableEmployee("Исполнитель")
    val session = planning.propose(work.id, employee, date, start, end, listOf(employee)).await().execution.id
    results.submit(session, employee, ResultType.COMPLETED, null, null).await()
    request("POST", "/api/works/${work.id}/cancel", 409, """{"reason":"Поздно"}""")
    assertError("POST", "/api/orders/$orderId/accept", 409, "Не все работы завершены")
    request("POST", "/api/orders/$orderId/complete", 409)
    works.cancel(open.id, "Лишняя").await()
    assertTrue(request("GET", "/api/orders/$orderId", 200).get("readyForHandover").asBoolean())
    request("POST", "/api/orders/$orderId/accept", 200)
    assertTrue(request("POST", "/api/orders/$orderId/complete", 200).get("suggestFeedback").asBoolean())
    assertTrue(request("GET", "/api/notifications", 200).any { it.get("kind").asString() == "FEEDBACK_REMINDER" })
    request("PUT", notePath, 200, """{"type":"Замечание","title":"Корпус","content":"После"}""")
    assertFalse(request("PUT", "/api/orders/$orderId/feedback", 200, """{"feedback":"Принято"}""").get("suggestFeedback").asBoolean())
    val audit = request("GET", "/api/orders/$orderId/history", 200)
    val noteEvent = audit.first { it.get("eventType").asString() == "NOTE_UPDATED" }
    assertTrue(noteEvent.get("actorId").asLong() > 0)
    assertEquals("До", noteEvent.get("changes").first().get("previous").asString())
    assertEquals("После", noteEvent.get("changes").first().get("current").asString())
    assertTrue(request("GET", "/api/orders?archived=true", 200).any { it.get("id").asLong() == orderId })
    assertFalse(request("GET", "/api/orders", 200).any { it.get("id").asLong() == orderId })
  }

  @Test
  fun `availability conflicts are reported immediately and can be replanned`() {
    val alice = createAvailableEmployee("Алиса")
    val bob = createAvailableEmployee("Боб")
    val worker = accountToken(employeeId = alice, plan = true)
    val peer = accountToken(employeeId = bob)
    val order = createOrder()
    val work = createWork(order.id, 2)
    val session = planning.propose(work.id, alice, date, start, end, listOf(alice, bob)).await().execution.id
    planning.respond(session, bob, true).await()
    val proposed = planning.propose(work.id, alice, date, LocalTime.of(12, 0), LocalTime.of(13, 0), listOf(alice, bob)).await().execution.id
    val candidates = request("GET", "/api/plan/employees?date=$date&startTime=10:00&endTime=12:00", 200, token = worker)
    assertTrue(candidates.first { it.get("employee").get("id").asLong() == alice }.get("conflicts").any { it.asLong() == session })
    val interval = employees.listAvailability(alice).await().single()
    val changed = request(
      "PUT",
      "/api/employees/$alice/availability/${interval.id}",
      200,
      """{"date":"$date","startTime":"14:00","endTime":"18:00"}""",
      worker,
    )
    val conflicts = changed.get("conflicts")
    val cancelled = conflicts.first { it.get("executionId").asLong() == session }
    assertEquals("CANCELLED", cancelled.get("status").asString())
    assertEquals("PROPOSED", conflicts.first { it.get("executionId").asLong() == proposed }.get("status").asString())
    assertTrue(cancelled.get("alternatives").any { it.get("startTime").asString().startsWith("14:00") })
    assertFalse(request("GET", "/api/plan?date=$date&employeeId=$bob", 200, token = peer).any { it.get("execution").get("id").asLong() == session })
    val notification = request("GET", "/api/notifications", 200, token = peer).first { it.get("kind").asString() == "EXECUTION_CANCELLED" }
    assertFalse(request("GET", "/api/notifications", 200, token = worker).any { it.get("kind").asString() == "EXECUTION_CANCELLED" })
    request("POST", "/api/notifications/${notification.get("id").asLong()}/read", 404, token = worker)
    request("POST", "/api/notifications/${notification.get("id").asLong()}/read", 200, token = peer)
    request("POST", "/api/notifications/${notification.get("id").asLong()}/read", 200, token = peer)
    val moved = request(
      "POST",
      "/api/executions/$proposed/move",
      200,
      """{"date":"$date","startTime":"14:00","endTime":"15:00","participantIds":[$alice,$bob],"reason":"Смена графика"}""",
      worker,
    )
    assertEquals("PROPOSED", moved.get("execution").get("status").asString())
    assertEquals(ExecutionStatus.CANCELLED, planning.get(proposed).await().execution.status)
  }

  @Test
  fun `other accepted participants can append comments to immutable results`() {
    val alice = createAvailableEmployee("Алиса")
    val bob = createAvailableEmployee("Боб")
    val work = createWork(createOrder().id, 2)
    val session = planning.propose(work.id, alice, date, start, end, listOf(alice, bob)).await().execution.id
    planning.respond(session, bob, true).await()
    results.submit(session, alice, ResultType.COMPLETED, null, null).await()
    val path = "/api/executions/$session/result/comments"
    request("POST", path, 403, """{"content":"Повтор автора"}""", accountToken(employeeId = alice))
    request("POST", path, 200, """{"content":"Проверил сборку"}""", accountToken(employeeId = bob))
    assertEquals(bob, request("GET", path, 200).first().get("employeeId").asLong())
    assertEquals(ResultType.COMPLETED, results.get(session).await().result)
  }

  @Test
  fun `order cancellation preserves completed work and notifies the other employee`() {
    val order = createOrder()
    val completed = createWork(order.id)
    val open = createWork(order.id, 2)
    val first = createAvailableEmployee("Первый")
    val second = createAvailableEmployee("Второй")
    val organizer = accountToken(Role.ADMIN, first)
    val employee = accountToken(employeeId = second)
    val finished = planning.propose(completed.id, first, date, start, end, listOf(first)).await().execution.id
    results.submit(finished, first, ResultType.COMPLETED, null, null).await()
    val future = planning.propose(open.id, first, date, LocalTime.of(13, 0), LocalTime.of(15, 0), listOf(first, second)).await().execution.id
    planning.respond(future, second, true).await()
    request("POST", "/api/orders/${order.id}/cancel", 200, """{"reason":"Отмена проекта"}""", organizer)
    assertEquals(WorkStatus.COMPLETED, works.get(completed.id).await().status)
    assertEquals(WorkStatus.CANCELLED, works.get(open.id).await().status)
    assertEquals(ResultType.COMPLETED, results.get(finished).await().result)
    assertEquals(ExecutionStatus.CANCELLED, planning.get(future).await().execution.status)
    assertTrue(request("GET", "/api/notifications", 200, token = employee).any { it.get("kind").asString() == "EXECUTION_CANCELLED" })
    assertFalse(request("GET", "/api/notifications", 200, token = organizer).any { it.get("kind").asString() == "EXECUTION_CANCELLED" })
    val audit = request("GET", "/api/works/${open.id}/history", 200)
    val executionChange = audit.first { it.get("eventType").asString() == "EXECUTION_CANCELLED" }.get("changes").first()
    assertEquals("AGREED", executionChange.get("previous").asString())
    assertEquals("CANCELLED", executionChange.get("current").asString())
    val workChange = audit.first { it.get("eventType").asString() == "WORK_CANCELLED" }.get("changes").first()
    assertEquals("NOT_STARTED", workChange.get("previous").asString())
    assertEquals("CANCELLED", workChange.get("current").asString())
  }

  @Test
  fun `result reminders are generated once and status stays unchanged`() {
    val order = createOrder()
    val work = createWork(order.id)
    val employee = createAvailableEmployee("Участник")
    val token = accountToken(employeeId = employee)
    val session = planning.propose(work.id, employee, date, start, end, listOf(employee)).await().execution.id
    db.sql("UPDATE executions SET date = CURRENT_DATE - 2 WHERE id = :id").bind("id", session).then().block()
    repeat(2) { notifications.remind().block(Duration.ofSeconds(10)) }
    val items = request("GET", "/api/notifications", 200, token = token).filter { it.get("executionId").asLong() == session }
    assertEquals(1, items.count { it.get("kind").asString() == "RESULT_REQUEST" })
    assertEquals(1, items.count { it.get("kind").asString() == "RESULT_REMINDER" })
    request("POST", "/api/executions/$session/result", 201, """{"employeeId":$employee,"result":"NOT_STARTED","reason":"Нет материала"}""", token)
    assertEquals(WorkStatus.NOT_STARTED, works.get(work.id).await().status)
    assertEquals(OrderStatus.NOT_STARTED, orders.get(order.id).await().status)
    val historyPath = "/api/works/${work.id}/history"
    assertFalse(request("GET", historyPath, 200).any { it.get("eventType").asString() == "EXECUTION_RESULT" })
    val result = request("GET", "$historyPath?extended=true", 200).first { it.get("eventType").asString() == "EXECUTION_RESULT" }
    assertEquals("Нет материала", result.get("reason").asString())
  }

  private fun eventCount(details: String): Long = db.sql("SELECT count(*) AS total FROM event_log WHERE details = :details")
    .bind("details", details).map { it.column<Long>("total") }.one().await()

  private fun assertError(method: String, path: String, status: Int, message: String, body: String = "", token: String? = admin) {
    assertTrue(request(method, path, status, body, token).get("message").asString().contains(message))
  }

  private fun request(method: String, path: String, status: Int, body: String = "", token: String? = admin): tools.jackson.databind.JsonNode = json.readTree(raw(method, path, status, body, token).ifEmpty { "null" })

  private fun raw(method: String, path: String, status: Int, body: String = "", token: String? = admin): String {
    val request = HttpRequest.newBuilder(URI.create("http://localhost:$port$path"))
      .header("Content-Type", "application/json")
      .timeout(Duration.ofSeconds(10))
      .apply { token?.let { header("Authorization", "Bearer $it") } }
      .method(method, HttpRequest.BodyPublishers.ofString(body))
      .build()
    val response = http.send(request, HttpResponse.BodyHandlers.ofString())
    assertEquals(status, response.statusCode(), response.body())
    return response.body()
  }
}
