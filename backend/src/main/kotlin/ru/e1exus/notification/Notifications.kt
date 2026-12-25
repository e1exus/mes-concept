package ru.e1exus.notification

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.access.Account
import ru.e1exus.common.application.actor
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.Cancellation
import java.time.OffsetDateTime

data class Notification(
  val id: Long,
  val kind: String,
  val orderId: Long?,
  val workId: Long?,
  val executionId: Long?,
  val message: String,
  val createdAt: OffsetDateTime,
  val readAt: OffsetDateTime?,
)

@EnableScheduling
@Service
class Notifications(private val db: DatabaseClient, private val events: EventRepository) {
  fun list(account: Account) = visible(
    db.sql(
      """
    SELECT * FROM notifications WHERE account_id = :account OR employee_id = :employee ORDER BY id DESC
      """.trimIndent(),
    ),
    account,
  ).map(::notification).all()

  @Transactional
  fun read(id: Long, account: Account): Mono<Notification> = visible(
    db.sql(
      """
    UPDATE notifications SET read_at = CURRENT_TIMESTAMP
    WHERE id = :id AND read_at IS NULL AND (account_id = :account OR employee_id = :employee)
    RETURNING *
      """.trimIndent(),
    ).bind("id", id),
    account,
  ).map(::notification).one().flatMap { item ->
    events.save("NOTIFICATION_READ", "Прочитано уведомление $id", item.orderId, item.workId, extended = true).thenReturn(item)
  }.switchIfEmpty(
    visible(
      db.sql(
        """
    SELECT * FROM notifications WHERE id = :id AND (account_id = :account OR employee_id = :employee)
        """.trimIndent(),
      ).bind("id", id),
      account,
    ).map(::notification).one(),
  ).orNotFound("Уведомление не найдено")

  fun cancelled(cancellation: Cancellation, reason: String) = db.sql(
    "SELECT w.order_id, w.id AS work_id FROM executions e JOIN works w ON w.id = e.work_id WHERE e.id = :id",
  ).bind("id", cancellation.id).map { it.column<Long>("order_id") to it.column<Long>("work_id") }.one()
    .flatMap { (orderId, workId) ->
      events.save("EXECUTION_CANCELLED", "Выполнение ${cancellation.id} отменено", orderId, workId, changes = listOf(cancellation.statusChange), reason = reason)
        .then(execution(cancellation.id, "EXECUTION_CANCELLED", reason))
    }

  fun execution(id: Long, kind: String, message: String) = Mono.deferContextual { context ->
    record(
      db.sql(
        """
      INSERT INTO notifications (employee_id, kind, message, order_id, work_id, execution_id, dedup_key)
      SELECT p.employee_id, :kind, :message, w.order_id, w.id, e.id, :kind || ':' || e.id || ':' || p.employee_id
      FROM executions e JOIN works w ON w.id = e.work_id JOIN execution_participants p ON p.execution_id = e.id
      WHERE e.id = :id AND p.employee_id IS DISTINCT FROM :initiator
      ON CONFLICT (dedup_key) DO NOTHING RETURNING *
        """.trimIndent(),
      ).bind("id", id).bind("kind", kind).bind("message", message)
        .bindNullable("initiator", context.actor()?.employeeId),
    )
  }

  fun feedback(orderId: Long) = Mono.deferContextual { context ->
    val account = context.actor()?.id ?: return@deferContextual Mono.empty<Void>()
    record(
      db.sql(
        """
      INSERT INTO notifications (account_id, kind, message, order_id, dedup_key)
      SELECT :account, 'FEEDBACK_REMINDER', 'Можно запросить отзыв клиента', id, 'FEEDBACK_REMINDER:' || id
      FROM orders WHERE id = :id AND feedback IS NULL
      ON CONFLICT (dedup_key) DO NOTHING RETURNING *
        """.trimIndent(),
      ).bind("account", account).bind("id", orderId),
    )
  }

  @Scheduled(fixedDelay = 60_000)
  @Transactional
  fun remind(): Mono<Void> = Mono.defer {
    record(
      db.sql(
        """
      INSERT INTO notifications (employee_id, kind, message, order_id, work_id, execution_id, dedup_key)
      SELECT p.employee_id, r.kind, r.message, w.order_id, w.id, e.id, r.kind || ':' || e.id || ':' || p.employee_id
      FROM executions e JOIN works w ON w.id = e.work_id JOIN orders o ON o.id = w.order_id
      JOIN execution_participants p ON p.execution_id = e.id
      CROSS JOIN (VALUES ('RESULT_REQUEST', 'Сохраните результат сессии', INTERVAL '0 hours'),
                         ('RESULT_REMINDER', 'По сессии ещё нет результата', INTERVAL '24 hours')) AS r(kind, message, wait)
      WHERE e.status = 'AGREED' AND p.accepted IS TRUE AND e.date + e.end_time + r.wait <= :now
        AND w.status IN ('NOT_STARTED', 'IN_PROGRESS') AND o.status NOT IN ('CANCELLED', 'COMPLETED')
        AND NOT EXISTS (SELECT 1 FROM execution_results x WHERE x.execution_id = e.id)
      ON CONFLICT (dedup_key) DO NOTHING RETURNING *
        """.trimIndent(),
      ).bind("now", java.time.LocalDateTime.now()),
    )
  }

  private fun record(sql: DatabaseClient.GenericExecuteSpec) = sql.map(::notification).all().collectList().flatMap { items ->
    reactor.core.publisher.Flux.fromIterable(items).concatMap {
      events.save("NOTIFICATION_CREATED", "Создано уведомление ${it.id}: ${it.kind}", it.orderId, it.workId, extended = true)
    }.then()
  }

  private fun visible(sql: DatabaseClient.GenericExecuteSpec, account: Account) = sql.bind("account", account.id).bindNullable("employee", account.employeeId)

  private fun notification(row: Readable) = Notification(
    row.column("id"),
    row.column("kind"),
    row.get("order_id", Long::class.javaObjectType),
    row.get("work_id", Long::class.javaObjectType),
    row.get("execution_id", Long::class.javaObjectType),
    row.column("message"),
    row.column("created_at"),
    row.get("read_at", OffsetDateTime::class.java),
  )
}
