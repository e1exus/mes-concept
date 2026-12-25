package ru.e1exus.order.application

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.common.application.change
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.InvalidInputException
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.order.domain.ConfigurationDocument
import ru.e1exus.order.domain.Order
import ru.e1exus.common.presentation.validateDeadline
import java.time.LocalDate

@Service
class OrderService(
  private val orders: OrderRepository,
  private val events: EventRepository,
) {
  private val logger = LoggerFactory.getLogger(OrderService::class.java)

  @Transactional
  fun create(source: String, model: String, configuration: String, description: String?, deadline: LocalDate, document: ConfigurationDocument? = null): Mono<Order> {
    validateDeadline(deadline)
    if (configuration.isBlank() && document == null) throw InvalidInputException("Укажите текст конфигурации или приложите документ")
    return orders.create(source, model, configuration, description, deadline).flatMap { id ->
      saveDocument(id, document).then(events.save("ORDER_CREATED", "Создан заказ", id)).then(get(id))
    }.doOnNext { logger.info("Создан заказ id={}", it.id) }
  }

  fun get(id: Long) = orders.find(id).orNotFound("Заказ не найден")

  fun list(archived: Boolean? = null) = orders.findAll(archived)

  fun document(id: Long) = orders.findDocument(id).orNotFound("Документ конфигурации не найден")

  @Transactional
  fun feedback(id: Long, value: String?): Mono<Order> = orders.findForUpdate(id).orNotFound("Заказ не найден").flatMap { order ->
    val feedback = value?.trim()?.takeIf(String::isNotEmpty)
    val changed = change("feedback", order.feedback, feedback) ?: return@flatMap Mono.just(order)
    orders.saveFeedback(id, feedback)
      .then(events.save("ORDER_FEEDBACK_UPDATED", "Изменён отзыв клиента", id, changes = listOf(changed))).then(get(id))
  }

  private fun saveDocument(id: Long, document: ConfigurationDocument?, remove: Boolean = false) = if (document != null || remove) orders.saveDocument(id, document) else Mono.empty<Void>()

  @Transactional
  fun update(id: Long, configuration: String, description: String?, deadline: LocalDate, reason: String?, document: ConfigurationDocument? = null, removeDocument: Boolean = false, boatModel: String? = null, source: String? = null): Mono<Order> = orders.findForUpdate(id).orNotFound("Заказ не найден").flatMap { order ->
    if (order.deadline != deadline) validateDeadline(deadline)
    if (order.isClosed()) throw ConflictException("Закрытый заказ нельзя изменять")
    if (boatModel != null && boatModel != order.boatModel || source != null && source != order.source) {
      throw ConflictException("Модель и источник заказа изменить нельзя")
    }
    val deadlineChanged = order.deadline != deadline
    if (deadlineChanged && reason.isNullOrBlank()) {
      throw ConflictException("Для изменения срока укажите причину")
    }

    val filename = if (removeDocument) null else document?.filename ?: order.configurationFilename
    if (configuration.isBlank() && filename == null) throw InvalidInputException("Укажите текст конфигурации или приложите документ")
    val changes = listOfNotNull(
      change("configuration", order.configuration, configuration),
      change("description", order.description, description),
      change("deadline", order.deadline, deadline),
      change("configurationFilename", order.configurationFilename, filename),
    )
    val documentChange = if (document != null || removeDocument) {
      orders.findDocument(id)
        .map { "SHA-256 " + digest(it.content) }.defaultIfEmpty("").map {
          change("configurationDocument", it.ifEmpty { null }, document?.let { d -> "SHA-256 " + digest(d.content) })?.let(::listOf).orEmpty()
        }
    } else {
      Mono.just(emptyList())
    }

    documentChange.flatMap { fileChanges ->
      if (changes.isEmpty() && fileChanges.isEmpty()) return@flatMap Mono.just(order)
      orders.update(id, configuration, description, deadline).then(saveDocument(id, document, removeDocument))
        .then(events.save("ORDER_UPDATED", "Изменён заказ", id, changes = changes + fileChanges, reason = reason?.takeIf { deadlineChanged }))
        .then(get(id))
    }
  }

  private fun digest(content: ByteArray) = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(content))
}
