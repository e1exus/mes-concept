package ru.e1exus.notes

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireOrders

@RestController
class NoteController(private val notes: Notes) {
  @GetMapping("/api/orders/{orderId}/notes", "/api/works/{workId}/notes")
  fun list(@PathVariable(required = false) orderId: Long?, @PathVariable(required = false) workId: Long?) = checkOrderAccess(orderId).let {
    notes.list(orderId, workId)
  }

  @PostMapping("/api/orders/{orderId}/notes", "/api/works/{workId}/notes")
  fun create(@PathVariable(required = false) orderId: Long?, @PathVariable(required = false) workId: Long?, @RequestBody request: NoteText) = checkOrderAccess(orderId).let {
    notes.create(orderId, workId, request).asAccount()
  }

  @PutMapping("/api/orders/{orderId}/notes/{id}", "/api/works/{workId}/notes/{id}")
  fun update(@PathVariable(required = false) orderId: Long?, @PathVariable(required = false) workId: Long?, @PathVariable id: Long, @RequestBody request: NoteText) = checkOrderAccess(orderId).let {
    notes.update(orderId, workId, id, request).asAccount()
  }

  private fun checkOrderAccess(orderId: Long?) {
    if (orderId != null) currentAccount().requireOrders()
  }
}
