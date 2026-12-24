package ru.e1exus.history.presentation

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireAdmin
import ru.e1exus.access.requireOrders
import ru.e1exus.history.application.HistoryService

@RestController
class HistoryController(private val service: HistoryService) {
  @GetMapping("/api/history")
  fun list(@RequestParam(defaultValue = "false") extended: Boolean) = service.find(null, null, checked(extended, orderAccess = true))

  @GetMapping("/api/orders/{id}/history")
  fun order(@PathVariable id: Long, @RequestParam(defaultValue = "false") extended: Boolean) = service.find(id, null, checked(extended, orderAccess = true))

  @GetMapping("/api/works/{id}/history")
  fun work(@PathVariable id: Long, @RequestParam(defaultValue = "false") extended: Boolean) = service.find(null, id, checked(extended))

  private fun checked(extended: Boolean, orderAccess: Boolean = false): Boolean {
    val account = currentAccount()
    if (extended) account.requireAdmin()
    if (orderAccess) account.requireOrders()
    return extended
  }
}
