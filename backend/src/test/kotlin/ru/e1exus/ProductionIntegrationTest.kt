package ru.e1exus

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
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
import java.time.LocalDate
import java.time.LocalTime

@SpringBootTest
@Transactional
class ProductionIntegrationTest {

  @Autowired
  lateinit var orders: OrderService

  @Autowired
  lateinit var works: WorkService

  @Autowired
  lateinit var employees: EmployeeService

  @Autowired
  lateinit var planning: PlanningService

  @Autowired
  lateinit var results: ExecutionResultService

  @Autowired
  lateinit var lifecycle: OrderLifecycleService

  @Autowired
  lateinit var history: HistoryService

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
    )

  private fun createWork(orderId: Long, minParticipants: Int = 1) =
    works.create(
      orderId,
      "Сборка",
      "Сборка корпуса",
      null,
      date.plusDays(20),
      minParticipants
    )

  private fun createAvailableEmployee(name: String): Long {
    val employee = employees.create(name)

    employees.addAvailability(
      employee.id,
      date,
      LocalTime.of(9, 0),
      LocalTime.of(18, 0)
    )

    return employee.id
  }

  @Test
  fun `first work changes order status`() {
    val order = createOrder()

    assertEquals(OrderStatus.REGISTERED, order.status)

    val work = createWork(order.id)

    assertEquals(WorkStatus.NOT_STARTED, work.status)
    assertEquals(OrderStatus.NOT_STARTED, orders.get(order.id).status)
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
    )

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
    )

    assertEquals(ExecutionStatus.AGREED, agreed.execution.status)
    assertEquals(WorkStatus.NOT_STARTED, works.get(work.id).status)

    assertThrows(ConflictException::class.java) {
      planning.propose(
        work.id,
        ivan,
        date,
        LocalTime.of(11, 0),
        LocalTime.of(13, 0),
        listOf(ivan, anna)
      )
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
    )

    assertEquals(ExecutionStatus.AGREED, execution.execution.status)

    val interval = employees.listAvailability(ivan).first()

    employees.updateAvailability(
      ivan,
      interval.id,
      date,
      LocalTime.of(13, 0),
      LocalTime.of(18, 0)
    )

    assertEquals(
      ExecutionStatus.CANCELLED,
      planning.get(execution.execution.id).execution.status
    )

    assertEquals(WorkStatus.NOT_STARTED, works.get(work.id).status)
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
    )

    results.submit(
      execution.execution.id,
      ivan,
      ResultType.WORKED,
      "Собрали каркас корпуса",
      null
    )

    assertEquals(WorkStatus.IN_PROGRESS, works.get(work.id).status)
    assertEquals(OrderStatus.ACTIVE, orders.get(order.id).status)

    assertThrows(ConflictException::class.java) {
      results.submit(
        execution.execution.id,
        ivan,
        ResultType.COMPLETED,
        null,
        null
      )
    }

    assertNotNull(results.get(execution.execution.id))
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
    )

    results.submit(
      execution.execution.id,
      ivan,
      ResultType.COMPLETED,
      "Корпус готов",
      null
    )

    assertEquals(WorkStatus.COMPLETED, works.get(work.id).status)
    assertEquals(OrderStatus.ACTIVE, orders.get(order.id).status)

    assertThrows(ConflictException::class.java) {
      lifecycle.complete(order.id)
    }

    lifecycle.accept(order.id)

    val completed = lifecycle.complete(order.id)

    assertTrue(completed.customerAccepted)
    assertEquals(OrderStatus.COMPLETED, completed.status)

    val events = history.getOrderHistory(order.id)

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
    )

    assertEquals(OrderStatus.CANCELLED, cancelled.status)
    assertEquals("Клиент отказался", cancelled.cancelReason)
    assertEquals(WorkStatus.CANCELLED, works.get(work.id).status)

    assertThrows(ConflictException::class.java) {
      lifecycle.cancel(order.id, "Повторная отмена")
    }
  }

  @Test
  fun `employee outside availability cannot join execution`() {
    val order = createOrder()
    val work = createWork(order.id)
    val ivan = employees.create("Иван")

    assertFalse(
      employees.isAvailable(ivan.id, date, start, end)
    )

    assertThrows(ConflictException::class.java) {
      planning.propose(
        work.id,
        ivan.id,
        date,
        start,
        end,
        listOf(ivan.id)
      )
    }
  }
}