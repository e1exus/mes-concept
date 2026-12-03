package ru.e1exus.planning.infrastructure

import com.google.protobuf.InvalidProtocolBufferException
import org.apache.kafka.clients.admin.NewTopic
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Component
import org.springframework.transaction.ReactiveTransactionManager
import org.springframework.transaction.reactive.TransactionalOperator
import org.springframework.util.backoff.FixedBackOff
import reactor.core.publisher.Mono
import ru.e1exus.planning.application.PlanningService
import ru.e1exus.staff.STAFF_EVENTS
import ru.e1exus.staff.rpc.StaffEvent
import java.time.Duration
import java.time.OffsetDateTime

@Configuration
class StaffEventsConfig {
  @Bean
  fun staffEventsTopic() = NewTopic(STAFF_EVENTS, 1, 1)

  @Bean
  fun rejectedStaffEventsTopic() = NewTopic("$STAFF_EVENTS.DLT", 1, 1)

  @Bean
  fun staffEventErrors(kafka: KafkaTemplate<String, ByteArray>): DefaultErrorHandler {
    val recoverer = DeadLetterPublishingRecoverer(kafka)
    recoverer.setFailIfSendResultIsError(true)
    return DefaultErrorHandler(recoverer, FixedBackOff(1_000, FixedBackOff.UNLIMITED_ATTEMPTS)).apply {
      addNotRetryableExceptions(InvalidProtocolBufferException::class.java, IllegalArgumentException::class.java)
    }
  }
}

@Component
class StaffEvents(
  private val db: DatabaseClient,
  private val planning: PlanningService,
  transactionManager: ReactiveTransactionManager,
) {
  private val transaction = TransactionalOperator.create(transactionManager)

  @KafkaListener(topics = [STAFF_EVENTS])
  fun receive(payload: ByteArray) {
    val event = StaffEvent.parseFrom(payload)
    require(event.id > 0 && event.employeeId > 0 && event.type.isNotBlank())
    val occurredAt = runCatching { OffsetDateTime.parse(event.occurredAt) }
      .getOrElse { throw IllegalArgumentException("Некорректное время события staff", it) }
    val insert = db.sql(
      """
      INSERT INTO event_log (staff_event_id, event_type, details, created_at)
      VALUES (:id, :type, :details, :at)
      ON CONFLICT (staff_event_id) DO NOTHING
      """.trimIndent(),
    )
      .bind("id", event.id).bind("type", event.type).bind("details", event.details).bind("at", occurredAt)

    transaction.transactional(
      insert.fetch().rowsUpdated().flatMap { inserted ->
        if (inserted > 0 && (event.type == "AVAILABILITY_UPDATED" || event.type == "AVAILABILITY_DELETED")) {
          planning.cancelUnavailable(event.employeeId)
        } else {
          Mono.empty<Void>()
        }
      },
    ).block(Duration.ofSeconds(10))
  }
}
