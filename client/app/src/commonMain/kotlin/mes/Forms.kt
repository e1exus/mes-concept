package mes

import androidx.compose.runtime.*
import kotlin.io.encoding.Base64
import kotlinx.serialization.json.JsonElement

data class Command(
    val method: String,
    val path: String,
    val data: Record? = null,
    val success: String = "Изменения сохранены.",
    val confirm: String? = null,
    val verifyPath: String = path,
    val verified: ((JsonElement?) -> Boolean)? = null,
    val next: ((JsonElement) -> Page?)? = null,
    val availability: Boolean = false,
    val archives: Boolean = false,
) {
    companion object {
        fun action(path: String, check: String, confirm: String? = null, success: String = "Изменения сохранены.",
                   data: Record? = null, applied: ((JsonElement?) -> Boolean)? = null, archives: Boolean = false) =
            Command("POST", path, data, success, confirm, check, applied, archives = archives)
    }
}

data class Option(val value: String, val label: String)
data class Field(
    val key: String,
    val caption: String,
    val hint: String,
    val kind: String = "text",
    val required: Boolean = true,
    val options: List<Option> = emptyList(),
)

class Draft(
    val title: String,
    val page: Page,
    val inputs: List<Field>,
    private val initial: Map<String, String> = emptyMap(),
    val submitTitle: String = "Сохранить",
    val scheduling: Boolean = false,
    val newInterval: Boolean = false,
    val minimum: Int = 0,
    val currentSession: Long? = null,
    val attachmentName: String = "",
    val attachmentAllowed: Boolean = false,
    members: Set<Long> = emptySet(),
    private val extraCheck: ((Draft, Runtime) -> Map<String, String>)? = null,
    private val make: ((Draft) -> Command)? = null,
) {
    private val values = mutableStateMapOf<String, String>().apply { putAll(initial) }
    val errors = mutableStateMapOf<String, String>()
    var selected by mutableStateOf(members)
    var candidates by mutableStateOf<List<Record>?>(null)
    private val originalDeadline = initial["deadline"]
    var before = emptySet<Long>()
    var finding by mutableStateOf(false)
    var file by mutableStateOf<Transfer?>(null)
    var removeFile by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var uncertain by mutableStateOf<Command?>(null)
    var checkResult by mutableStateOf<String?>(null)
    var retryAfterCheck = false
    var changed by mutableStateOf(false)
        private set
    val isRecovery get() = make == null

    operator fun get(key: String) = values[key].orEmpty().trim()
    fun update(key: String, value: String) {
        values[key] = value
        errors.remove(key)
        changed = true
        if (key in timeKeys) {
            candidates = null
            error = null
            timeKeys.forEach { errors.remove(it) }
        }
    }
    fun raw(key: String) = values[key].orEmpty()
    fun candidateKey() = timeKeys.joinToString("/") { this[it] }
    fun toggle(id: Long) { selected = if (id in selected) selected - id else selected + id; changed = true }
    fun setAttachment(value: Transfer) { file = value; removeFile = false; changed = true; errors.remove("configuration") }
    fun clearAttachment() { file = null; removeFile = true; changed = true }

    fun eligible(item: Record): Boolean = item.flag("available") &&
        item.values("conflicts").all { currentSession != null && it.toLongOrNull() == currentSession }

    fun suggestSlot(runtime: Runtime, now: String) {
        if ((!scheduling && !newInterval) || "${this["date"]}T${this["startTime"]}" > now) return
        val hour = now.substring(11, 13).toInt() + 1
        val today = now.take(10)
        values["date"] = if (hour < 22) today else runtime.dateOffset(today, 1)
        val start = if (hour < 22) maxOf(9, hour) else 9
        values["startTime"] = start.toString().padStart(2, '0') + ":00"
        values["endTime"] = "${start + 2}:00"
    }

    fun pastStart(now: String): Boolean {
        val unchanged = !scheduling && !newInterval && initial["date"] == this["date"] && initial["startTime"] == this["startTime"]
        if (unchanged && "${this["date"]}T${this["endTime"]}" > now) return false
        return validTime(this["startTime"]) && "${this["date"]}T${this["startTime"]}" <= now
    }

    fun checkTime(runtime: Runtime, now: String): Boolean {
        timeKeys.forEach { errors.remove(it) }
        if (!validDate(runtime, this["date"])) errors["date"] = "Выберите дату."
        if (!validTime(this["startTime"])) errors["startTime"] = "Введите время в формате ЧЧ:ММ."
        if (this["date"] < now.take(10)) errors["date"] = "Выберите сегодня или более позднюю дату."
        else if (pastStart(now)) {
            errors["startTime"] = "Выберите время позже ${now.substring(11, 16)}."
        }
        if (!validTime(this["endTime"]) || this["endTime"] <= this["startTime"]) {
            errors["endTime"] = "Окончание должно быть позже начала."
        }
        return timeKeys.none { it in errors }
    }

    fun command(runtime: Runtime, now: String): Command? {
        errors.clear()
        error = null
        for (field in inputs) {
            val value = this[field.key]
            if (value.isBlank() && field.required) errors[field.key] = "Заполните поле."
            else if (field.key in setOf("stage", "title") && value.length > 200) errors[field.key] = "Допустимо до 200 символов."
            else if (value.isNotEmpty() && field.kind == "date" && !validDate(runtime, value)) errors[field.key] = "Укажите существующую дату."
            else if (field.key == "deadline" && value.isNotEmpty() && value != originalDeadline && value < now.take(10))
                errors[field.key] = "Срок не может быть в прошлом."
            else if (value.isNotEmpty() && field.kind == "number" && (value.toIntOrNull() ?: 0) < 1) errors[field.key] = "Введите целое число от 1."
        }
        if (scheduling || inputs.any { it.key == "startTime" }) checkTime(runtime, now)
        if (scheduling && errors.isEmpty()) {
            val available = candidates?.filter(::eligible)?.mapNotNull { it.obj("employee").id() }.orEmpty()
            if (candidates == null) error = "Сначала проверьте доступность участников."
            else if (selected.size < minimum) error = "Выберите участников. Минимум: $minimum."
            else if (!available.containsAll(selected)) error = "Уберите недоступных участников или измените время."
        }
        errors.putAll(extraCheck?.invoke(this, runtime).orEmpty())
        return if (errors.isEmpty() && error == null) make?.invoke(this) else null
    }

    companion object {
        private val timeKeys = listOf("date", "startTime", "endTime")
        fun recovery(command: Command, page: Page) = Draft("Проверить операцию", page, emptyList()).apply { uncertain = command }
        private fun validTime(value: String) = Regex("([01][0-9]|2[0-3]):[0-5][0-9]").matches(value)
        private fun validDate(runtime: Runtime, value: String) =
            Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value) && runCatching { runtime.dateMillis(value) }.isSuccess
    }
}

private fun input(value: Record, vararg names: String) = names.associateWith(value::text)
private val details = Field("description", "Описание", "Дополнительные детали для команды.", "multi", false)
private val reason = Field("reason", "Причина", "Объясните изменение участникам и для истории.", "multi")
private val timeFields = listOf(
    Field("date", "Дата", "", "date"),
    Field("startTime", "Начало", "", "time"),
    Field("endTime", "Окончание", "", "time"),
)
private fun Draft.interval() = fields("date" to this["date"], "startTime" to this["startTime"], "endTime" to this["endTime"])

fun orderDraft(page: Page, order: Record? = null): Draft {
    val existing = order != null
    val path = order?.id()?.let { "/api/orders/$it" } ?: "/api/orders"
    val fields = buildList {
        add(Field("boatModel", "Модель лодки", "Модель из заказа. После создания она фиксируется.", if (existing) "fixed" else "text"))
        add(Field("source", "Источник", "Например, сайт или прямой заказ.", if (existing) "fixed" else "text"))
        add(Field("deadline", "Срок изготовления", "Дата окончания заказа.", "date"))
        if (existing) add(reason.copy(caption = "Причина изменения срока", required = false))
        add(Field("configuration", "Конфигурация", "Опишите характеристики или приложите документ.", "multi", false))
        add(details)
    }
    return Draft(if (existing) "Изменить заказ" else "Новый заказ", page, fields,
        order?.let { input(it, "boatModel", "source", "deadline", "configuration", "description") }.orEmpty(),
        if (existing) "Сохранить заказ" else "Создать заказ", attachmentName = order?.text("configurationFilename").orEmpty(),
        attachmentAllowed = true, extraCheck = { draft, _ ->
            buildMap {
                if (draft["boatModel"].length > 200) put("boatModel", "Допустимо до 200 символов.")
                if (draft["source"].length > 100) put("source", "Допустимо до 100 символов.")
                if (draft["configuration"].isBlank() && draft.file == null && (draft.attachmentName.isBlank() || draft.removeFile)) {
                    put("configuration", "Введите характеристики или приложите документ.")
                }
                if (existing && order.text("deadline") != draft["deadline"] && draft["reason"].isBlank()) put("reason", "Объясните изменение срока.")
            }
        },
    ) { d ->
        val attrs = fields("configuration" to d["configuration"], "description" to d["description"].ifBlank { null },
            "deadline" to d["deadline"])
        val file = d.file?.let { fields("filename" to it.name, "content" to Base64.encode(it.bytes)) }
        val payload = if (existing) fields("reason" to d["reason"].ifBlank { null }, "removeDocument" to d.removeFile, "document" to file)
            else fields("source" to d["source"], "boatModel" to d["boatModel"], "document" to file)
        Command(if (existing) "PUT" else "POST", path, Record(attrs + payload), success = if (existing) "Заказ сохранён." else "Заказ зарегистрирован.",
            next = if (existing) null else { result -> result.record().id()?.let { Page(Screen.ORDER, it) } })
    }
}

fun stageDraft(page: Page, existing: List<Record>) = Draft("Новый этап", page,
    listOf(Field("name", "Название этапа", "Этап объединяет работы одного заказа. Работы можно добавить позже.")),
    submitTitle = "Создать этап", extraCheck = { d, _ ->
        when {
            d["name"].length > 200 -> mapOf("name" to "Допустимо до 200 символов.")
            existing.any { it.text("name") == d["name"] } -> mapOf("name" to "Такой этап уже есть в заказе.")
            else -> emptyMap()
        }
    }) { d ->
    Command("POST", "${page.path}/stages", fields("name" to d["name"]), success = "Этап создан.",
        verified = { result -> result.records().any { it.text("name") == d["name"] } })
}

fun workDraft(page: Page, orderId: Long, stages: List<Record>, work: Record? = null, stage: String = ""): Draft {
    val editing = work != null
    val fields = listOf(
        Field("title", "Название работы", "Коротко назовите результат работы."),
        Field("stage", "Этап", "", "choice", options = stages.map { it.text("name") }.map { Option(it, it) }),
        Field("minParticipants", "Минимум участников", "Сколько сотрудников нужно для выполнения.", "number"),
        Field("deadline", "Срок работы", "Можно оставить пустым.", "date", false), details,
    )
    val path = if (editing) "/api/works/${work.id()}" else "/api/orders/$orderId/works"
    return Draft(if (editing) "Изменить работу" else "Добавить работу", page, fields,
        work?.let { input(it, "title", "stage", "deadline", "description", "minParticipants") } ?: mapOf("minParticipants" to "2", "stage" to stage),
        if (editing) "Сохранить работу" else "Добавить работу",
    ) { d ->
        Command(if (editing) "PUT" else "POST", path,
            fields("title" to d["title"], "stage" to d["stage"], "minParticipants" to d["minParticipants"].toInt(),
                "deadline" to d["deadline"].ifBlank { null }, "description" to d["description"].ifBlank { null }),
            next = if (editing) null else { response -> response.record().id()?.let { Page(Screen.WORK, it) } })
    }
}

fun intervalDraft(page: Page, day: String, interval: Record? = null): Draft {
    val root = "/api/employees/${page.key}/availability"
    val id = interval?.id()
    val path = id?.let { "$root/$it" } ?: root
    return Draft(if (id == null) "Добавить интервал" else "Изменить интервал", page, timeFields,
        interval?.let { input(it, "date", "startTime", "endTime").mapValues { (key, value) -> if (key == "date") value else value.take(5) } }
            ?: mapOf("date" to day, "startTime" to "09:00", "endTime" to "18:00"),
        "Сохранить интервал", newInterval = id == null,
    ) { d ->
        Command(if (id == null) "POST" else "PUT", path, d.interval(), verifyPath = root,
            confirm = if (interval != null && (d["date"] != interval.text("date") || d["startTime"] > interval.text("startTime").take(5) || d["endTime"] < interval.text("endTime").take(5)))
                "Изменить доступность? Согласованные сессии вне нового интервала будут отменены. Участники получат уведомления." else null,
            verified = if (id == null) null else { value ->
                value.records().any { row -> row.id() == id && row.text("date") == d["date"] && row.period() == "${d["startTime"]}–${d["endTime"]}" }
            }, availability = true)
    }
}

fun sessionDraft(page: Page, user: Account, work: Record, day: String, execution: Record? = null, slot: Record? = null): Draft {
    val move = execution != null && execution.execution().text("status") != "CANCELLED"
    val previous = execution?.execution()
    val whenOn = slot ?: previous?.takeIf { move }
    val initial = whenOn?.let { input(it, "date", "startTime", "endTime").mapValues { (key, value) -> if (key == "date") value else value.take(5) } }
        ?: mapOf("date" to day, "startTime" to "09:00", "endTime" to "11:00")
    val workPath = "/api/works/${work.id()}/executions"
    val path = if (move) "/api/executions/${previous?.id()}/move" else workPath
    val selected = execution?.rows("participants")?.mapNotNull { it.id("employeeId") }?.toSet()
        ?: setOfNotNull(user.employee)
    return Draft(if (move) "Перенести сессию" else "Предложить сессию", page,
        if (move) timeFields + reason else timeFields, initial,
        if (move) "Перенести сессию" else "Отправить предложение", scheduling = true,
        minimum = work.id("minParticipants")?.toInt() ?: 1, currentSession = previous?.id()?.takeIf { move }, members = selected,
    ) { d ->
        val specifics = fields("participantIds" to d.selected, "reason" to d["reason"].ifBlank { null }, "creatorId" to user.employee)
        Command("POST", path, Record(d.interval() + specifics),
            success = if (move) "Новое время отправлено на согласование." else "Предложение сохранено.",
            confirm = if (move) "${d["date"]} · ${d["startTime"]}–${d["endTime"]}\nСтарая сессия будет отменена. Участники получат новое приглашение." else null,
            verifyPath = workPath, next = { response -> response.record().execution().id()?.let { Page(Screen.SESSION, it) } })
    }
}

fun resultDraft(page: Page, employee: Long, context: String): Draft = Draft("Как прошла сессия?", page,
    listOf(Field("result", "Итог", context, "choice", options = listOf(
        Option("WORKED", "Поработали"), Option("COMPLETED", "Завершили"), Option("NOT_STARTED", "Не приступили"),
    )), Field("report", "Что сделали?", "", "multi", false)),
    submitTitle = "Сохранить результат",
    extraCheck = { draft, _ -> if (draft["result"] == "WORKED" && draft["report"].isBlank()) mapOf("report" to "Добавьте краткий отчёт.") else emptyMap() },
) { d ->
    val path = "${page.path}/result"
    Command("POST", path, fields("employeeId" to employee, "result" to d["result"],
        "report" to d["report"].ifBlank { null }.takeUnless { d["result"] == "NOT_STARTED" },
        "reason" to d["report"].ifBlank { null }.takeIf { d["result"] == "NOT_STARTED" }),
        success = "Результат сохранён для всех участников.",
        confirm = "${d.inputs.first().options.first { it.value == d["result"] }.label}\n${d["report"]}\nПосле сохранения общий результат изменить нельзя.",
        verified = { value -> value.record().let { it.id() != null && it.id("employeeId") == employee && it.text("result") == d["result"] &&
            it.text(if (d["result"] == "NOT_STARTED") "reason" else "report") == d["report"] } })
}

fun cancelDraft(page: Page, title: String, consequence: String) = Draft(title, page, listOf(reason), submitTitle = title) { d ->
    Command("POST", "${page.path}/cancel", fields("reason" to d["reason"]), success = "Отмена сохранена.", confirm = consequence,
        verifyPath = page.path, verified = { it.record().execution().text("status") == "CANCELLED" })
}

fun textDraft(page: Page, title: String, path: String, key: String, hint: String, value: String = "", put: Boolean = false) =
    Draft(title, page, listOf(Field(key, title, hint, if (key == "name") "text" else "multi", !put)), mapOf(key to value)) {
        Command(if (put) "PUT" else "POST", path, fields(key to it[key].ifBlank { null }),
            verifyPath = if (put) page.path else path)
    }

fun noteDraft(page: Page, note: Record?) = Draft(if (note == null) "Добавить заметку" else "Изменить заметку", page,
    listOf(Field("type", "Тип", "Тема заметки."), Field("title", "Заголовок", "Коротко о записи."),
        Field("content", "Текст", "Запишите наблюдение или решение.", "multi")),
    note?.obj("text")?.let { input(it, "type", "title", "content") } ?: mapOf("type" to "Производство"),
) { d ->
    Command(if (note == null) "POST" else "PUT", if (note == null) page.path else "${page.path}/${note.id()}",
        fields("type" to d["type"], "title" to d["title"], "content" to d["content"]), verifyPath = page.path)
}

fun accountDraft(page: Page, people: List<Record>, account: Record?): Draft {
    val editing = account != null
    val initial = account?.let { input(it, "username", "employeeId", "role", "manageOrders", "plan", "enabled") }
        ?: mapOf("role" to "PARTICIPANT", "enabled" to "true")
    val inputs = buildList {
        add(Field("username", "Логин", "Уникальное имя для входа.", if (editing) "fixed" else "text"))
        if (!editing) add(Field("password", "Временный пароль", "Передайте пароль владельцу. Минимум 8 символов.", "password"))
        add(Field("employeeId", "Сотрудник", "Связь нужна для доступности и участия.", "choice", false,
            listOf(Option("", "Без привязки")) + people.map { Option(it.text("id"), it.text("name")) }))
        add(Field("role", "Роль", "Администратор управляет аккаунтами.", "choice",
            options = listOf(Option("PARTICIPANT", "Участник"), Option("ADMIN", "Администратор"))))
        add(Field("manageOrders", "Управление заказами", "Создание, чтение и изменение заказов.", "toggle", false))
        add(Field("plan", "Планирование", "Управление производственными сессиями.", "toggle", false))
        add(Field("enabled", "Доступ включён", "Отключённый аккаунт не может войти.", "toggle", false))
    }
    return Draft(if (editing) "Изменить аккаунт" else "Создать аккаунт", page, inputs, initial,
        extraCheck = { d, _ ->
            buildMap {
                if (!editing && d["password"].length < 8) put("password", "Введите минимум 8 символов.")
                if (!editing && !Regex("[A-Za-z0-9._-]{1,80}").matches(d["username"])) put("username", "Используйте латиницу, цифры, точку, дефис или подчёркивание.")
            }
        },
    ) { d ->
        val access = fields("employeeId" to d["employeeId"].toLongOrNull(), "role" to d["role"],
            "manageOrders" to (d["manageOrders"] == "true"), "plan" to (d["plan"] == "true"), "enabled" to (d["enabled"] == "true"))
        Command(if (editing) "PUT" else "POST", if (editing) "/api/accounts/${account.id()}" else "/api/accounts",
            if (editing) access else fields("username" to d["username"], "password" to d["password"], "access" to access),
            confirm = if (editing) "Изменение прав отзывает текущие сессии аккаунта. Продолжить?" else null, verifyPath = "/api/accounts")
    }
}
