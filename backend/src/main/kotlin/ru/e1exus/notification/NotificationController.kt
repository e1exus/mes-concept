package ru.e1exus.notification

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount

@RestController
class NotificationController(private val notifications: Notifications) {
  @GetMapping("/api/notifications")
  fun list() = notifications.list(currentAccount())

  @PostMapping("/api/notifications/{id}/read")
  fun read(@PathVariable id: Long) = currentAccount().let { notifications.read(id, it).asAccount(it) }
}
