package ru.e1exus.common.domain

class NotFoundException(message: String) : RuntimeException(message)

class ConflictException(message: String) : RuntimeException(message)

class InvalidInputException(message: String) : RuntimeException(message)
