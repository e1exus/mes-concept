package ru.e1exus.work.infrastructure

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.work.application.port.WorkRepository
import ru.e1exus.work.domain.Work
import ru.e1exus.work.domain.WorkStatus
import java.time.LocalDate

@Repository
class R2dbcWorkRepository(private val db: DatabaseClient) : WorkRepository {
  override fun create(orderId: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int) =
    db.sql("""
      INSERT INTO works (order_id, stage, title, description, deadline, min_participants, status)
      VALUES (:orderId, :stage, :title, :description, :deadline, :minParticipants, 'NOT_STARTED')
      RETURNING id
    """.trimIndent())
      .bind("orderId", orderId).bind("stage", stage).bind("title", title).bindNullable("description", description)
      .bindNullable("deadline", deadline).bind("minParticipants", minParticipants)
      .map { it.column<Long>("id") }.one()

  override fun find(id: Long) =
    db.sql("SELECT * FROM works WHERE id = :id").bind("id", id).map(::work).one()

  override fun findForUpdate(id: Long) =
    db.sql("SELECT * FROM works WHERE id = :id FOR UPDATE").bind("id", id).map(::work).one()

  override fun findByOrder(orderId: Long) =
    db.sql("SELECT * FROM works WHERE order_id = :orderId ORDER BY id").bind("orderId", orderId).map(::work).all()

  override fun update(id: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int) =
    db.sql("""
      UPDATE works
      SET stage = :stage, title = :title, description = :description, deadline = :deadline, min_participants = :minParticipants
      WHERE id = :id
    """.trimIndent())
      .bind("id", id).bind("stage", stage).bind("title", title).bindNullable("description", description)
      .bindNullable("deadline", deadline).bind("minParticipants", minParticipants).then()

  override fun updateStatus(id: Long, status: WorkStatus) =
    db.sql("UPDATE works SET status = :status WHERE id = :id").bind("status", status.name).bind("id", id).then()

  private fun work(row: Readable) = Work(
    row.column("id"),
    row.column("order_id"),
    row.column("stage"),
    row.column("title"),
    row.get("description", String::class.java),
    row.get("deadline", LocalDate::class.java),
    row.column("min_participants"),
    WorkStatus.valueOf(row.column("status"))
  )
}
