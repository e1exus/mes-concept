package ru.e1exus.notes

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.common.application.change
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository
import ru.e1exus.work.application.port.WorkRepository

data class NoteText(val type: String, val title: String, val content: String)
data class Note(val id: Long, val orderId: Long?, val workId: Long?, val text: NoteText)

@Service
class Notes(
  private val db: DatabaseClient,
  private val orders: OrderRepository,
  private val works: WorkRepository,
  private val events: EventRepository,
) {
  fun list(orderId: Long?, workId: Long?) = parent(orderId, workId).thenMany(
    scope(
      db.sql(
        """
    SELECT * FROM notes WHERE order_id IS NOT DISTINCT FROM :order AND work_id IS NOT DISTINCT FROM :work ORDER BY id
        """.trimIndent(),
      ),
      orderId,
      workId,
    ).map(::note).all(),
  )

  @Transactional
  fun create(orderId: Long?, workId: Long?, text: NoteText) = parent(orderId, workId).flatMap { context ->
    validate(text)
    scope(
      bindText(
        db.sql(
          """
      INSERT INTO notes (order_id, work_id, type, title, content) VALUES (:order, :work, :type, :title, :content) RETURNING *
          """.trimIndent(),
        ),
        text,
      ),
      orderId,
      workId,
    ).map(::note).one().flatMap { note ->
      events.save("NOTE_CREATED", "Создана заметка ${note.id}", context, workId).thenReturn(note)
    }
  }

  @Transactional
  fun update(orderId: Long?, workId: Long?, id: Long, text: NoteText) = parent(orderId, workId).flatMap { context ->
    validate(text)
    scope(
      db.sql(
        """
      SELECT * FROM notes WHERE id = :id AND order_id IS NOT DISTINCT FROM :order AND work_id IS NOT DISTINCT FROM :work FOR UPDATE
        """.trimIndent(),
      ).bind("id", id),
      orderId,
      workId,
    ).map(::note).one().orNotFound("Заметка не найдена").flatMap { old ->
      val changes = listOfNotNull(
        change("type", old.text.type, text.type),
        change("title", old.text.title, text.title),
        change("content", old.text.content, text.content),
      )
      if (changes.isEmpty()) return@flatMap Mono.just(old)
      bindText(db.sql("UPDATE notes SET type = :type, title = :title, content = :content WHERE id = :id RETURNING *").bind("id", id), text)
        .map(::note).one().flatMap { note ->
          events.save("NOTE_UPDATED", "Изменена заметка $id", context, workId, changes).thenReturn(note)
        }
    }
  }

  private fun parent(order: Long?, work: Long?) = if (work != null) {
    works.find(work).orNotFound("Работа не найдена").map { it.orderId }
  } else {
    orders.find(requireNotNull(order)).orNotFound("Заказ не найден").map { it.id }
  }

  private fun validate(text: NoteText) = validateInput(listOf(text.type, text.title, text.content).all { it.isNotBlank() }, "Укажите тип, название и содержание заметки")

  private fun scope(sql: DatabaseClient.GenericExecuteSpec, order: Long?, work: Long?) = sql.bindNullable("order", order).bindNullable("work", work)

  private fun bindText(sql: DatabaseClient.GenericExecuteSpec, text: NoteText) = sql.bind("type", text.type).bind("title", text.title).bind("content", text.content)

  private fun note(row: Readable) = Note(
    row.column("id"),
    row.get("order_id", Long::class.javaObjectType),
    row.get("work_id", Long::class.javaObjectType),
    NoteText(row.column("type"), row.column("title"), row.column("content")),
  )
}
