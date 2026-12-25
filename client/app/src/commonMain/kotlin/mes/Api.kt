package mes

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

typealias Record = JsonObject

fun Record.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
fun Record.id(key: String = "id") = (get(key) as? JsonPrimitive)?.longOrNull
fun Record.flag(key: String) = (get(key) as? JsonPrimitive)?.booleanOrNull == true
fun Record.obj(key: String) = get(key) as? JsonObject ?: JsonObject(emptyMap())
fun Record.rows(key: String) = get(key).records()
fun Record.values(key: String) = (get(key) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
fun JsonElement?.records() = (this as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
fun JsonElement?.record() = this as? JsonObject ?: JsonObject(emptyMap())
fun fields(vararg values: Pair<String, Any?>) = JsonObject(values.associate { it.first to jsonValue(it.second) })
private fun jsonValue(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Iterable<*> -> JsonArray(value.map(::jsonValue))
    else -> JsonPrimitive(value.toString())
}

data class Transfer(val name: String, val bytes: ByteArray)

data class Reply(val status: Int, val bytes: ByteArray, val disposition: String? = null)
fun interface Transport {
    suspend fun exchange(url: String, method: String, token: String?, body: ByteArray?): Reply
}

interface Runtime {
    val transport: Transport
    val defaultServer: String get() = "https://45.95.235.85"
    fun preference(key: String): String?
    fun preference(key: String, value: String)
    fun validServer(url: String): Boolean
    fun timestamp(value: String, zone: String): String = value.take(16)
    fun now(zone: String): String
    fun validZone(zone: String): Boolean
    fun dateOffset(date: String, days: Long): String
    fun monday(date: String): String
    fun formatDate(date: String): String
    fun dateMillis(date: String): Long
    fun dateFromMillis(millis: Long): String
}

class ApiError(val status: Int, override val message: String) : Exception(message) {
    val uncertain get() = status == 0 || status >= 500
}

class Api(private val endpoint: String, private val transport: Transport, private val token: String? = null) {
    private suspend fun call(path: String, method: String = "GET", data: Record? = null): Reply {
        val response = try {
            transport.exchange(endpoint + path, method, token, data?.toString()?.encodeToByteArray())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw ApiError(0, "Сервер не ответил. Проверьте адрес и соединение.")
        }
        if (response.status !in 200..299) {
            val message = runCatching { Json.parseToJsonElement(response.bytes.decodeToString()).record().text("message") }
                .getOrNull().orEmpty()
            throw ApiError(response.status, message.ifBlank {
                when (response.status) {
                    401 -> "Сессия истекла. Войдите снова."
                    403 -> "Недостаточно прав."
                    404 -> "Запись не найдена."
                    else -> "Сервер вернул ошибку ${response.status}."
                }
            })
        }
        return response
    }

    suspend fun json(path: String, method: String = "GET", body: Record? = null): JsonElement {
        val bytes = call(path, method, body).bytes
        return if (bytes.isEmpty()) JsonNull else try {
            Json.parseToJsonElement(bytes.decodeToString())
        } catch (_: IllegalArgumentException) {
            throw ApiError(502, "Не удалось прочитать ответ сервера.")
        }
    }

    suspend fun get(path: String) = json(path).record()
    suspend fun list(path: String) = json(path).records()
    suspend fun optional(path: String): Record? = try {
        get(path)
    } catch (e: ApiError) {
        if (e.status == 404) null else throw e
    }

    suspend fun file(path: String, name: String) = Transfer(name, call(path).bytes)
}

data class Account(val id: Long, val username: String, val admin: Boolean, val employee: Long?, val orders: Boolean, val planning: Boolean) {
    constructor(item: Record) : this(
        requireNotNull(item.id()), item.text("username"), item.text("role") == "ADMIN", item.id("employeeId"),
        item.flag("manageOrders") || item.text("role") == "ADMIN", item.flag("plan") || item.text("role") == "ADMIN",
    )
}

fun statusLabel(status: String) = when (status) {
    "REGISTERED" -> "Зарегистрирован"
    "NOT_STARTED" -> "Не начато"
    "ACTIVE" -> "Активен"
    "IN_PROGRESS" -> "В работе"
    "COMPLETED" -> "Завершено"
    "CANCELLED" -> "Отменено"
    "AGREED" -> "Согласована"
    "PROPOSED" -> "Ожидает согласия"
    else -> status
}

fun Record.closed() = text("status") in setOf("COMPLETED", "CANCELLED")
fun Record.period() = "${text("startTime").take(5)}–${text("endTime").take(5)}"
fun Record.execution() = get("execution").record().ifEmptyRecord(this)
private fun Record.ifEmptyRecord(fallback: Record) = if (isEmpty()) fallback else this

fun Record.statusName(order: Boolean = false) = when (val status = text("status")) {
    "NOT_STARTED" -> if (order) "Не начат" else "Не начата"
    "CANCELLED" -> if (order) "Отменён" else "Отменена"
    "COMPLETED" -> if (order) "Завершён" else "Завершена"
    else -> statusLabel(status)
}

fun resultLabel(code: String) = when (code) {
    "WORKED" -> "Поработали"
    "COMPLETED" -> "Завершили"
    else -> "Не приступили"
}

fun Runtime.dayTitle(date: String): String {
    val days = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье")
    return days[((dateMillis(date) - dateMillis(monday(date))) / 86400000).toInt()] + ", " + formatDate(date)
}
