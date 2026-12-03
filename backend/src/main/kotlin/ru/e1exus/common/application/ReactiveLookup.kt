package ru.e1exus.common.application

import reactor.core.publisher.Mono
import ru.e1exus.common.domain.NotFoundException

fun <T : Any> Mono<T>.orNotFound(message: String): Mono<T> =
  switchIfEmpty(Mono.error { NotFoundException(message) })
