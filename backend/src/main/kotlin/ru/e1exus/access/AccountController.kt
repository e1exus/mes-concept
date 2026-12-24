package ru.e1exus.access

import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class Credentials(val username: String, val password: String)
data class NewAccount(val username: String, val password: String, val access: AccountForm)

@RestController
class AccountController(private val accounts: Accounts) {
  @PostMapping("/api/session/login")
  fun login(@RequestBody request: Credentials) = accounts.login(request.username, request.password)

  @GetMapping("/api/session")
  fun session() = currentAccount()

  @PostMapping("/api/session/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  fun logout(@RequestHeader(HttpHeaders.AUTHORIZATION) authorization: String) = accounts.logout(authorization.substringAfter(' '))

  @GetMapping("/api/accounts")
  fun list() = accounts.list().also { currentAccount().requireAdmin() }

  @PostMapping("/api/accounts")
  @ResponseStatus(HttpStatus.CREATED)
  fun create(@RequestBody request: NewAccount) = accounts.create(request.username, request.password, request.access)
    .also { currentAccount().requireAdmin() }

  @PutMapping("/api/accounts/{id}")
  fun update(@PathVariable id: Long, @RequestBody request: AccountForm) = currentAccount().let { actor ->
    actor.requireAdmin()
    authorize(actor.id != id)
    accounts.update(id, request)
  }
}
