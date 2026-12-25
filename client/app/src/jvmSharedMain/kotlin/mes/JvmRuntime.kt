package mes

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

abstract class JvmRuntime(private val localHttp: Boolean) : Runtime {
    override val transport = Transport { url, method, token, data ->
        withContext(Dispatchers.IO) {
            val connection = URI(url).toURL().openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.requestMethod = method
                connection.connectTimeout = 8_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("Accept", "application/json, application/octet-stream")
                token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
                if (data != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.setFixedLengthStreamingMode(data.size)
                    connection.outputStream.use { it.write(data) }
                }
                val status = connection.responseCode
                val stream = if (status >= 400) connection.errorStream else connection.inputStream
                val bytes = stream?.use {
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = it.read(buffer)
                        if (count < 0) break
                        if (output.size() + count > 12_000_000) error("Слишком большой ответ")
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: ByteArray(0)
                Reply(status, bytes, connection.getHeaderField("Content-Disposition"))
            } finally {
                connection.disconnect()
            }
        }
    }

    override fun validServer(url: String) = runCatching {
        val uri = URI(url)
        uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null &&
            (uri.scheme == "https" || (localHttp && uri.scheme == "http"))
    }.getOrDefault(false)

    override fun timestamp(value: String, zone: String) = runCatching {
        Instant.parse(value).atZone(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
    }.getOrElse { value.replace('T', ' ').take(16) }
    override fun now(zone: String) = LocalDateTime.now(ZoneId.of(zone)).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
    override fun validZone(zone: String) = runCatching { ZoneId.of(zone) }.isSuccess
    override fun dateOffset(date: String, days: Long) = LocalDate.parse(date).plusDays(days).toString()
    override fun monday(date: String) = LocalDate.parse(date).let { it.minusDays(it.dayOfWeek.value.toLong() - 1).toString() }
    override fun formatDate(date: String) = runCatching { LocalDate.parse(date).format(displayDate) }.getOrDefault(date)
    override fun dateMillis(date: String) = LocalDate.parse(date).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    override fun dateFromMillis(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()

    private val displayDate = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru"))
}
