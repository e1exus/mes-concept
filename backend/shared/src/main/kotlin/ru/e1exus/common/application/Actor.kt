package ru.e1exus.common.application

import reactor.core.publisher.Mono
import reactor.util.context.ContextView

data class Actor(val id: Long, val employeeId: Long?)
data class FieldChange(val field: String, val previous: String?, val current: String?)

fun ContextView.actor(): Actor? = getOrEmpty<Actor>(Actor::class.java).orElse(null)

fun <T : Any> Mono<T>.withActor(id: Long, employeeId: Long? = null): Mono<T> = contextWrite { it.put(Actor::class.java, Actor(id, employeeId)) }

fun change(field: String, previous: Any?, current: Any?): FieldChange? = if (previous == current) null else FieldChange(field, previous?.toString(), current?.toString())
