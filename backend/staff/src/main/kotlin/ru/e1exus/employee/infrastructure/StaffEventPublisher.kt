package ru.e1exus.employee.infrastructure

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.reactor.awaitSingleOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import org.springframework.context.SmartLifecycle
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component
import ru.e1exus.staff.STAFF_EVENTS

@Component
class StaffEventPublisher(
  private val outbox: StaffOutbox,
  private val kafka: KafkaTemplate<String, ByteArray>,
) : SmartLifecycle {
  private val logger = LoggerFactory.getLogger(javaClass)

  @Volatile
  private var running = false
  private var worker: Job? = null

  override fun isRunning() = running

  override fun getPhase() = 0

  override fun start() {
    running = true
    worker = CoroutineScope(Dispatchers.IO).launch {
      while (running) {
        try {
          val event = withTimeout(3_000) { outbox.next().awaitSingleOrNull() }
          if (event == null) {
            delay(300)
          } else {
            kafka.send(STAFF_EVENTS, event.employeeId.toString(), event.toByteArray()).await()
            withTimeout(3_000) { outbox.remove(event.id).awaitSingleOrNull() }
          }
        } catch (e: CancellationException) {
          if (e !is TimeoutCancellationException) throw e
          logger.warn("Истекло время операции с outbox, повтор через секунду")
          delay(1_000)
        } catch (e: Exception) {
          logger.warn("Ошибка отправки события, повтор через секунду", e)
          delay(1_000)
        }
      }
    }
  }

  override fun stop() {
    running = false
    val job = worker ?: return
    runBlocking {
      if (withTimeoutOrNull(12_000) { job.join() } == null) job.cancelAndJoin()
    }
  }
}
