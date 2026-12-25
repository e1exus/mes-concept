package ru.e1exus.order.presentation

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireOrders
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.order.application.OrderService
import ru.e1exus.order.domain.ConfigurationDocument
import ru.e1exus.order.domain.Order
import java.time.LocalDate

data class CreateOrderRequest(
  @field:Schema(description = "Источник заказа", example = "Сайт")
  val source: String,

  @field:Schema(description = "Модель лодки", example = "Моторная лодка М-5")
  val boatModel: String,

  @field:Schema(description = "Согласованная конфигурация лодки", example = "Алюминиевый корпус, мотор 40 л.с.")
  val configuration: String = "",

  @field:Schema(description = "Дополнительное описание")
  val description: String? = null,

  @field:Schema(description = "Срок изготовления", example = "2026-12-20")
  val deadline: LocalDate,
  val document: ConfigurationDocument? = null,
)

data class UpdateOrderRequest(
  @field:Schema(description = "Новая конфигурация лодки")
  val configuration: String = "",

  @field:Schema(description = "Описание заказа")
  val description: String? = null,

  @field:Schema(description = "Срок изготовления", example = "2026-12-25")
  val deadline: LocalDate,

  @field:Schema(description = "Причина изменения срока, обязательна при его изменении")
  val reason: String? = null,
  val document: ConfigurationDocument? = null,
  val removeDocument: Boolean = false,
  val boatModel: String? = null,
  val source: String? = null,
)

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Заказы", description = "Создание, просмотр и изменение производственных заказов")
class OrderController(
  private val service: OrderService,
) {

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Создать заказ", description = "Регистрирует заказ на изготовление лодки.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "201", description = "Заказ создан"),
      ApiResponse(responseCode = "400", description = "Некорректные данные заказа"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun create(@RequestBody request: CreateOrderRequest): Mono<Order> {
    validateInput(request.source.isNotBlank() && request.source.length <= 100, "source: укажите источник заказа до 100 символов")
    validateInput(request.boatModel.isNotBlank() && request.boatModel.length <= 200, "boatModel: укажите модель лодки до 200 символов")
    validateInput(request.configuration.isNotBlank() || request.document != null, "configuration: укажите текст или документ")
    validateDocument(request.document)
    val actor = currentAccount()
    actor.requireOrders()
    return service.create(request.source, request.boatModel, request.configuration, request.description, request.deadline, request.document).asAccount(actor)
  }

  @GetMapping
  @Operation(summary = "Список заказов", description = "Возвращает открытые заказы или архив при archived=true.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Список получен"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun list(@RequestParam(defaultValue = "false") archived: Boolean) = currentAccount().let { actor ->
    actor.requireOrders()
    service.list(archived)
  }

  @GetMapping("/{id}")
  @Operation(summary = "Получить заказ")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Заказ найден"),
      ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
      ApiResponse(responseCode = "404", description = "Заказ не найден"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun get(@Parameter(description = "Идентификатор заказа") @PathVariable id: Long) = currentAccount().let { actor ->
    actor.requireOrders()
    service.get(id)
  }

  @PutMapping("/{id}")
  @Operation(summary = "Изменить заказ", description = "Изменяет конфигурацию, описание и срок. Изменение срока требует причины. Модель и источник менять нельзя.")
  @ApiResponses(
    value = [
      ApiResponse(responseCode = "200", description = "Заказ изменён"),
      ApiResponse(responseCode = "400", description = "Некорректные данные"),
      ApiResponse(responseCode = "404", description = "Заказ не найден"),
      ApiResponse(responseCode = "409", description = "Заказ закрыт или не указана причина изменения срока"),
      ApiResponse(responseCode = "500", description = "Ошибка сервера"),
    ],
  )
  fun update(
    @Parameter(description = "Идентификатор заказа") @PathVariable id: Long,
    @RequestBody request: UpdateOrderRequest,
  ): Mono<Order> {
    validateDocument(request.document)
    validateInput(!request.removeDocument || request.document == null, "Нельзя одновременно заменить и удалить документ")
    val actor = currentAccount()
    actor.requireOrders()
    return service.update(id, request.configuration, request.description, request.deadline, request.reason, request.document, request.removeDocument, request.boatModel, request.source).asAccount(actor)
  }

  @GetMapping("/{id}/configuration-document")
  fun download(@PathVariable id: Long) = currentAccount().let { actor ->
    actor.requireOrders()
    service.document(id).map {
      ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(it.filename, Charsets.UTF_8).build().toString())
        .body(it.content)
    }
  }

  @PutMapping("/{id}/feedback")
  fun feedback(@PathVariable id: Long, @RequestBody request: FeedbackRequest) = currentAccount().let { actor ->
    actor.requireOrders()
    service.feedback(id, request.feedback).asAccount(actor)
  }

  private fun validateDocument(document: ConfigurationDocument?) {
    if (document == null) return
    validateInput(document.filename.isNotBlank() && document.filename.length <= 255 && document.filename.none { it.isISOControl() || it == '/' || it == '\\' }, "Некорректное имя файла")
    validateInput(document.content.size in 1..5_000_000, "Документ должен занимать от 1 байта до 5 МБ")
  }
}

data class FeedbackRequest(val feedback: String?)
