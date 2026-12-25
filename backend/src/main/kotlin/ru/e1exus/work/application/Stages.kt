package ru.e1exus.work.application

import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Mono
import ru.e1exus.common.application.orNotFound
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.infrastructure.column
import ru.e1exus.history.application.port.EventRepository
import ru.e1exus.order.application.port.OrderRepository

@Service
class Stages(private val db: DatabaseClient, private val orders: OrderRepository, private val events: EventRepository) {
  fun list(id: Long) = orders.find(id).orNotFound("Заказ не найден").thenMany(
    db.sql("SELECT name FROM production_stages WHERE order_id = :id ORDER BY name")
      .bind("id", id).map { it.column<String>("name") }.all(),
  )

  @Transactional
  fun create(id: Long, name: String) = orders.findForUpdate(id).orNotFound("Заказ не найден").flatMap {
    if (it.isClosed()) throw ConflictException("Заказ закрыт")
    ensure(id, name).thenReturn(name)
  }

  fun ensure(id: Long, name: String): Mono<Void> = db.sql("INSERT INTO production_stages (order_id, name) VALUES (:id, :name) ON CONFLICT DO NOTHING")
    .bind("id", id).bind("name", name).fetch().rowsUpdated()
    .flatMap { if (it == 0L) Mono.empty<Void>() else events.save("STAGE_CREATED", "Создан этап: $name", id) }
}
