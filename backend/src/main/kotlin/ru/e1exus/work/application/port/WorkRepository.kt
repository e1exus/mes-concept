package ru.e1exus.work.application.port

import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import ru.e1exus.work.domain.Work
import ru.e1exus.work.domain.WorkStatus
import java.time.LocalDate

interface WorkRepository {
  fun create(orderId: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int): Mono<Long>
  fun find(id: Long): Mono<Work>
  fun findForUpdate(id: Long): Mono<Work>
  fun findByOrder(orderId: Long): Flux<Work>
  fun update(id: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int): Mono<Void>
  fun updateStatus(id: Long, status: WorkStatus): Mono<Void>
}
