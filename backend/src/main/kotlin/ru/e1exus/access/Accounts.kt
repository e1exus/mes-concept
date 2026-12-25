package ru.e1exus.access

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import ru.e1exus.common.infrastructure.bindNullable
import ru.e1exus.common.infrastructure.column
import ru.e1exus.common.presentation.validateInput
import ru.e1exus.employee.infrastructure.StaffClient
import java.security.MessageDigest
import java.time.Duration
import java.util.UUID

enum class Role { PARTICIPANT, ADMIN }

data class Account(
  val id: Long,
  val username: String,
  val role: Role,
  val employeeId: Long?,
  val manageOrders: Boolean,
  val plan: Boolean,
  val enabled: Boolean,
) {
  val productionZone: String get() = java.time.ZoneId.systemDefault().id
}

data class AccountForm(
  val employeeId: Long? = null,
  val role: Role = Role.PARTICIPANT,
  val manageOrders: Boolean = false,
  val plan: Boolean = false,
  val enabled: Boolean = true,
)

@Service
class Accounts(private val db: DatabaseClient, private val staff: StaffClient) {
  private val encoder = BCryptPasswordEncoder()

  fun list() = db.sql("SELECT * FROM accounts ORDER BY id").map(::account).all()

  fun login(username: String, password: String): Mono<Map<String, Any>> {
    validatePassword(password)
    return db.sql("SELECT id, password_hash FROM accounts WHERE username = :username AND enabled")
      .bind("username", username).map { it.column<Long>("id") to it.column<String>("password_hash") }.one()
      .flatMap { (id, hash) ->
        Mono.fromCallable { encoder.matches(password, hash) }.subscribeOn(Schedulers.boundedElastic()).flatMap { matches ->
          if (!matches) return@flatMap Mono.error<Map<String, Any>>(unauthorized())
          val token = UUID.randomUUID().toString()
          db.sql("DELETE FROM access_tokens WHERE account_id = :id AND expires_at <= CURRENT_TIMESTAMP").bind("id", id).then()
            .then(
              db.sql(
                """
              INSERT INTO access_tokens (digest, account_id, expires_at) VALUES (:digest, :id, CURRENT_TIMESTAMP + INTERVAL '12 hours')
                """.trimIndent(),
              ).bind("digest", digest(token)).bind("id", id).then(),
            )
            .thenReturn(mapOf("accessToken" to token, "tokenType" to "Bearer", "expiresIn" to 43_200))
        }
      }.switchIfEmpty(Mono.error(::unauthorized))
  }

  fun authenticate(token: String) = db.sql(
    """
    SELECT a.* FROM accounts a JOIN access_tokens t ON t.account_id = a.id
    WHERE t.digest = :digest AND t.expires_at > CURRENT_TIMESTAMP AND a.enabled
    """.trimIndent(),
  ).bind("digest", digest(token)).map(::account).one()

  fun create(username: String, password: String, form: AccountForm, bootstrap: Boolean = false): Mono<Account> {
    validateInput(username.matches(Regex("[A-Za-z0-9._-]{1,80}")), "Некорректное имя пользователя")
    validatePassword(password)
    val sql = """
      INSERT INTO accounts (username, password_hash, role, employee_id, manage_orders, plan, enabled)
      VALUES (:username, :hash, :role, :employee, :manage, :plan, :enabled)
      ON CONFLICT DO NOTHING RETURNING *
    """.trimIndent()
    return checkEmployee(form.employeeId).then(Mono.fromCallable { encoder.encode(password) }.subscribeOn(Schedulers.boundedElastic()))
      .flatMap { hash ->
        bindForm(db.sql(sql).bind("username", username).bind("hash", hash), form).map(::account).one()
      }.let {
        if (bootstrap) it else it.switchIfEmpty(Mono.error(status(HttpStatus.CONFLICT, "Имя пользователя или сотрудник уже заняты")))
      }
  }

  @Transactional
  fun update(id: Long, form: AccountForm): Mono<Account> = checkEmployee(form.employeeId).then(
    bindForm(
      db.sql(
        """
      UPDATE accounts SET role = :role, employee_id = :employee, manage_orders = :manage, plan = :plan, enabled = :enabled
      WHERE id = :id AND (employee_id IS NULL OR employee_id IS NOT DISTINCT FROM :employee)
      RETURNING *
        """.trimIndent(),
      ).bind("id", id),
      form,
    ).map(::account).one(),
  ).switchIfEmpty(Mono.error(status(HttpStatus.CONFLICT, "Учётная запись не найдена или её привязка изменена"))).flatMap { account ->
    db.sql("DELETE FROM access_tokens WHERE account_id = :id").bind("id", id).then().thenReturn(account)
  }

  fun logout(token: String) = db.sql("DELETE FROM access_tokens WHERE digest = :digest").bind("digest", digest(token)).then()

  private fun checkEmployee(id: Long?) = if (id == null) Mono.empty<Void>() else staff.get(id).then()

  private fun validatePassword(password: String) = validateInput(password.length >= 8 && password.toByteArray().size <= 72, "Пароль должен содержать от 8 символов и до 72 байт")

  private fun bindForm(sql: DatabaseClient.GenericExecuteSpec, form: AccountForm) = sql.bind("role", form.role.name).bindNullable("employee", form.employeeId)
    .bind("manage", form.manageOrders).bind("plan", form.plan).bind("enabled", form.enabled)

  private fun account(row: io.r2dbc.spi.Readable) = Account(
    row.column("id"),
    row.column("username"),
    Role.valueOf(row.column("role")),
    row.get("employee_id", Long::class.javaObjectType),
    row.column("manage_orders"),
    row.column("plan"),
    row.column("enabled"),
  )

  private fun digest(token: String) = MessageDigest.getInstance("SHA-256").digest(token.toByteArray())

  private fun unauthorized() = status(HttpStatus.UNAUTHORIZED, "Неверное имя пользователя или пароль")
}

@Configuration
class BootstrapAccount {
  @Bean
  fun initialAdmin(
    accounts: Accounts,
    @Value("\${APP_ADMIN_USERNAME:admin}") username: String,
    @Value("\${APP_ADMIN_PASSWORD:}") password: String,
  ) = ApplicationRunner {
    if (password.isNotEmpty()) accounts.create(username, password, AccountForm(role = Role.ADMIN), bootstrap = true).block(Duration.ofSeconds(10))
  }
}

fun status(code: HttpStatus, message: String) = ResponseStatusException(code, message)
