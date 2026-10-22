
package ru.e1exus.common.presentation

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import ru.e1exus.common.domain.ConflictException
import ru.e1exus.common.domain.NotFoundException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MissingServletRequestParameterException

data class ApiError(
  val status: Int,
  val message: String
)

@RestControllerAdvice
class GlobalExceptionHandler {

  private val logger = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

  @ExceptionHandler(NotFoundException::class)
  fun notFound(e: NotFoundException) =
    ResponseEntity.status(HttpStatus.NOT_FOUND)
      .body(ApiError(404, e.message ?: "Объект не найден"))

  @ExceptionHandler(ConflictException::class)
  fun conflict(e: ConflictException) =
    ResponseEntity.status(HttpStatus.CONFLICT)
      .body(ApiError(409, e.message ?: "Операция невозможна"))

  @ExceptionHandler(MethodArgumentNotValidException::class)
  fun validation(e: MethodArgumentNotValidException): ResponseEntity<ApiError> {
    val message = e.bindingResult.fieldErrors.joinToString("; ") {
      "${it.field}: ${it.defaultMessage}"
    }
    return ResponseEntity.badRequest().body(ApiError(400, message))
  }

  @ExceptionHandler(HttpMessageNotReadableException::class)
  fun invalidJson(e: HttpMessageNotReadableException) =
    ResponseEntity.badRequest()
      .body(ApiError(400, "Некорректный JSON или значение поля"))

  @ExceptionHandler(MethodArgumentTypeMismatchException::class)
  fun invalidParameter(e: MethodArgumentTypeMismatchException) =
    ResponseEntity.badRequest()
      .body(ApiError(400, "Некорректный параметр: ${e.name}"))


  @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
  fun methodNotAllowed(e: HttpRequestMethodNotSupportedException) =
    ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
      .body(ApiError(405, "HTTP-метод не поддерживается"))

  @ExceptionHandler(MissingServletRequestParameterException::class)
  fun missingParameter(e: MissingServletRequestParameterException) =
    ResponseEntity.badRequest()
      .body(ApiError(400, "Отсутствует параметр: ${e.parameterName}"))

  @ExceptionHandler(Exception::class)
  fun unexpected(e: Exception): ResponseEntity<ApiError> {
    logger.error("Ошибка обработки запроса", e)
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
      .body(ApiError(500, "Внутренняя ошибка сервера"))
  }
}