package ru.e1exus.work.application

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.NotFoundException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.OrderStatus
import ru.e1exus.work.application.port.WorkRepository
import ru.e1exus.work.domain.Work
import ru.e1exus.work.domain.WorkStatus
import java.time.LocalDate
import ru.e1exus.order.application.port.OrderLifecycleRepository
import org.slf4j.LoggerFactory

@Service
class WorkService(
  private val works: WorkRepository,
  private val orders: OrderRepository,
  private val events: EventRepository,
  private val lifecycle: OrderLifecycleRepository
) {
  private val logger = LoggerFactory.getLogger(WorkService::class.java)

  @Transactional
  fun create(orderId: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int): Work {
    val order = orders.findForUpdate(orderId) ?: throw NotFoundException("Заказ не найден")

    if (order.isClosed()) {
      throw ConflictException("Нельзя добавить работу в закрытый заказ")
    }

    val id = works.create(orderId, stage, title, description, deadline, minParticipants)

    if (order.status == OrderStatus.REGISTERED) {
      orders.updateStatus(orderId, OrderStatus.NOT_STARTED)
      logger.info("Заказ id={} переведён в NOT_STARTED", orderId)
    }

    events.save("WORK_CREATED", "Создана работа: $title", orderId, id)
    logger.info("Создана работа id={}, orderId={}", id, orderId)

    return get(id)
  }

  fun get(id: Long): Work =
    works.find(id) ?: throw NotFoundException("Работа не найдена")

  fun list(orderId: Long): List<Work> {
    orders.find(orderId) ?: throw NotFoundException("Заказ не найден")
    return works.findByOrder(orderId)
  }

  @Transactional
  fun update(id: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int): Work {
    val work = get(id)
    val order = orders.findForUpdate(work.orderId) ?: throw NotFoundException("Заказ не найден")
    val lockedWork = works.findForUpdate(id) ?: throw NotFoundException("Работа не найдена")

    if (order.isClosed() || lockedWork.isClosed()) {
      throw ConflictException("Закрытую работу или работу закрытого заказа нельзя изменять")
    }

    works.update(id, stage, title, description, deadline, minParticipants)
    events.save("WORK_UPDATED", "Изменена работа: $title", work.orderId, id)
    logger.info("Изменена работа id={}, orderId={}", id, work.orderId)

    return get(id)
  }


  @Transactional
  fun cancel(id: Long, reason: String): Work {
    val work = get(id)
    val order = orders.findForUpdate(work.orderId)
      ?: throw NotFoundException("Заказ не найден")

    val lockedWork = works.findForUpdate(id)
      ?: throw NotFoundException("Работа не найдена")

    if (order.isClosed() || lockedWork.isClosed()) {
      throw ConflictException("Эту работу нельзя отменить")
    }

    if (reason.isBlank()) {
      throw ConflictException("Укажите причину отмены")
    }

    lifecycle.cancelExecutionsForWork(id, "Работа отменена: $reason")
    works.updateStatus(id, WorkStatus.CANCELLED)

    events.save(
      "WORK_CANCELLED",
      "Работа отменена. Причина: $reason",
      work.orderId,
      id
    )

    logger.warn("Отменена работа id={}, orderId={}", id, work.orderId)

    return get(id)
  }
}