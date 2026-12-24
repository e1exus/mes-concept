package ru.e1exus.work.presentation

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Flux
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireOrders
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.work.application.Stages

data class StageRequest(val name: String)

@RestController
class StageController(private val stages: Stages) {
  @GetMapping("/api/orders/{id}/stages")
  fun list(@PathVariable id: Long): Flux<StageRequest> {
    currentAccount().requireOrders()
    return stages.list(id).map(::StageRequest)
  }

  @PostMapping("/api/orders/{id}/stages")
  fun create(@PathVariable id: Long, @RequestBody request: StageRequest) = currentAccount().let { actor ->
    actor.requireOrders()
    validateInput(request.name.isNotBlank() && request.name.length <= 200, "Укажите название этапа до 200 символов")
    stages.create(id, request.name).map(::StageRequest).asAccount(actor)
  }
}
