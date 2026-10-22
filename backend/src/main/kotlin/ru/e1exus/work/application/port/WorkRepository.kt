package ru.e1exus.work.application.port

import ru.e1exus.work.domain.Work
import ru.e1exus.work.domain.WorkStatus
import java.time.LocalDate

interface WorkRepository {
  fun create(orderId: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int): Long
  fun find(id: Long): Work?
  fun findForUpdate(id: Long): Work?
  fun findByOrder(orderId: Long): List<Work>
  fun update(id: Long, stage: String, title: String, description: String?, deadline: LocalDate?, minParticipants: Int)
  fun updateStatus(id: Long, status: WorkStatus)
}