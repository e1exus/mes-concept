package ru.e1exus.access

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector
import org.springframework.security.web.SecurityFilterChain
import reactor.core.publisher.Mono
import ru.e1exus.common.application.withActor
import java.time.Duration

@Configuration
class Access {
  @Bean
  fun security(http: HttpSecurity): SecurityFilterChain = http
    .csrf { it.disable() }
    .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
    .authorizeHttpRequests {
      it.requestMatchers("/api/health", "/api/session/login", "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
        .anyRequest().authenticated()
    }
    .oauth2ResourceServer {
      it.opaqueToken { }
      it.authenticationEntryPoint { _, response, _ ->
        response.status = 401
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        response.contentType = "application/json"
        response.characterEncoding = "UTF-8"
        response.writer.write("""{"status":401,"message":"Требуется вход"}""")
      }
    }.build()

  @Bean
  fun tokenIntrospector(accounts: Accounts): OpaqueTokenIntrospector = OpaqueTokenIntrospector { token ->
    val account = accounts.authenticate(token).block(Duration.ofSeconds(4)) ?: throw BadOpaqueTokenException("Invalid session")
    DefaultOAuth2AuthenticatedPrincipal(account.username, mapOf("account" to account), emptyList())
  }
}

fun currentAccount(): Account {
  val principal = SecurityContextHolder.getContext().authentication?.principal as? DefaultOAuth2AuthenticatedPrincipal
  return principal?.getAttribute<Account>("account") ?: throw status(HttpStatus.UNAUTHORIZED, "Требуется вход")
}

fun Account.requireAdmin() = authorize(role == Role.ADMIN)
fun Account.requireOrders() = authorize(role == Role.ADMIN || manageOrders)
fun Account.requirePlanning() = authorize(role == Role.ADMIN || plan)
fun Account.requireEmployee(id: Long) = authorize(employeeId == id)
fun Account.requireEmployee(): Long = employeeId ?: throw status(HttpStatus.FORBIDDEN, "Нужна привязка к сотруднику")

fun authorize(allowed: Boolean) {
  if (!allowed) throw status(HttpStatus.FORBIDDEN, "Недостаточно прав")
}

fun <T : Any> Mono<T>.asAccount(account: Account = currentAccount()): Mono<T> = withActor(account.id, account.employeeId)
