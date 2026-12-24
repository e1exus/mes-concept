package ru.e1exus.common.presentation

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.async.AsyncRequestTimeoutException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.server.ResponseStatusException
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.InvalidInputException
import ru.e1exus.common.domain.NotFoundException
import tools.jackson.databind.DatabindException

data class ApiError(
  val status: Int,
  val message: String,
)

class UpstreamException(val status: HttpStatus, message: String, cause: Throwable) : RuntimeException(message, cause)

@RestControllerAdvice
class GlobalExceptionHandler {

  private val logger = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

  @ExceptionHandler(NotFoundException::class)
  fun notFound(e: NotFoundException) = ResponseEntity.status(HttpStatus.NOT_FOUND)
    .body(ApiError(404, e.message ?: "Объект не найден"))

  @ExceptionHandler(ConflictException::class)
  fun conflict(e: ConflictException) = ResponseEntity.status(HttpStatus.CONFLICT)
    .body(ApiError(409, e.message ?: "Операция невозможна"))

  @ExceptionHandler(InvalidInputException::class)
  fun validation(e: InvalidInputException) = ResponseEntity.badRequest().body(ApiError(400, e.message ?: "Некорректные данные"))

  @ExceptionHandler(HttpMessageNotReadableException::class)
  fun invalidJson(e: HttpMessageNotReadableException): ResponseEntity<ApiError> {
    val field = generateSequence(e.cause) { it.cause }.filterIsInstance<DatabindException>()
      .firstOrNull()?.path?.lastOrNull()?.propertyName
    val message = if (field == null) "Некорректный JSON или значение поля" else "Некорректное или отсутствующее поле $field"
    return ResponseEntity.badRequest().body(ApiError(400, message))
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException::class)
  fun invalidParameter(e: MethodArgumentTypeMismatchException) = ResponseEntity.badRequest()
    .body(ApiError(400, "Некорректный параметр: ${e.name}"))

  @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
  fun methodNotAllowed(e: HttpRequestMethodNotSupportedException) = ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
    .body(ApiError(405, "HTTP-метод не поддерживается"))

  @ExceptionHandler(MissingServletRequestParameterException::class)
  fun missingParameter(e: MissingServletRequestParameterException) = ResponseEntity.badRequest()
    .body(ApiError(400, "Отсутствует параметр: ${e.parameterName}"))

  @ExceptionHandler(UpstreamException::class)
  fun upstream(e: UpstreamException): ResponseEntity<ApiError> {
    logger.warn("Ошибка вызова staff", e.cause)
    return ResponseEntity.status(e.status).body(ApiError(e.status.value(), e.message.orEmpty()))
  }

  @ExceptionHandler(AsyncRequestTimeoutException::class)
  fun requestTimeout() = ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(ApiError(503, "Истекло время обработки запроса"))

  @ExceptionHandler(ResponseStatusException::class)
  fun responseStatus(e: ResponseStatusException) = ResponseEntity.status(e.statusCode)
    .body(ApiError(e.statusCode.value(), e.reason.orEmpty()))

  @ExceptionHandler(Exception::class)
  fun unexpected(e: Exception): ResponseEntity<ApiError> {
    logger.error("Ошибка обработки запроса", e)
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
      .body(ApiError(500, "Внутренняя ошибка сервера"))
  }
}
