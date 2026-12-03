package ru.e1exus.common.infrastructure

import io.r2dbc.spi.Readable
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec

inline fun <reified T : Any> Readable.column(name: String): T =
  requireNotNull(get(name, T::class.javaObjectType))

inline fun <reified T : Any> GenericExecuteSpec.bindNullable(name: String, value: T?): GenericExecuteSpec =
  if (value == null) bindNull(name, T::class.javaObjectType) else bind(name, value)
