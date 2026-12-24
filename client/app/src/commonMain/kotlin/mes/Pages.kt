package mes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun PageView(c: Controller, wide: Boolean, embedded: Boolean) {
    val page = c.page
    val user = c.account ?: return
    val state = c.state()
    if (page.screen == Screen.PLAN) {
        PlanPage(c, state)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
        if (c.canBack) TextButton(onClick = c::back, enabled = !c.busy) { Text(if (embedded) "Закрыть" else "‹ Назад") }
        val value = state.data
        val title = when (page.screen) {
            Screen.ORDER -> value?.item?.text("boatModel")
            Screen.WORK -> value?.item?.text("title")
            Screen.SESSION -> value?.works?.values?.firstOrNull()?.text("title")
            Screen.EMPLOYEE -> value?.item?.text("name")
            Screen.HISTORY -> if (page.context.isBlank()) "Журнал событий" else if (page.context.contains("/orders/")) "История заказа №${page.key}" else "История работы №${page.key}"
            Screen.AVAILABILITY -> "Моя доступность"
            else -> null
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Title(title?.takeIf(String::isNotBlank) ?: page.screen.title) }
            IconControl("↻", "Обновить", !state.running && !c.busy) { c.refresh() }
        }
        if (page.screen == Screen.ORDER) Hint("Заказ №${page.key}")
        LoadStatus(state) { c.refresh() }
        if (value == null) return@Column

        when (page.screen) {
            Screen.ORDERS -> OrdersPage(c, value)
            Screen.ORDER -> OrderPage(c, page, value)
            Screen.WORK -> WorkPage(c, page, value)
            Screen.SESSION -> SessionPage(c, page, value)
            Screen.AVAILABILITY, Screen.EMPLOYEE -> AvailabilityPage(c, page, value, wide)
            Screen.NOTICES -> NoticesPage(c, value)
            Screen.EMPLOYEES -> {
                if (user.admin) SoftButton("Добавить сотрудника", primary = true) {
                    c.edit(textDraft(page, "Имя сотрудника", "/api/employees", "name", "Имя и фамилия для расписания."))
                }
                Rows(value.list, "Сотрудников ещё нет.") { item ->
                    RowCard(item.text("name"), "Профиль и доступность") { item.id()?.let { c.open(Page(Screen.EMPLOYEE, it)) } }
                }
            }
            Screen.ACCOUNTS -> {
                SoftButton("Создать аккаунт", primary = true) { c.edit(accountDraft(page, value.employees, null)) }
                Rows(value.list, "Нет учётных записей.") { item ->
                    val id = item.id()
                    RowCard(item.text("username"), buildList {
                        add(if (item.text("role") == "ADMIN") "Администратор" else employeeName(value.employees, item.id("employeeId")))
                        if (item.flag("manageOrders")) add("Управление заказами")
                        if (item.flag("plan")) add("Планирование")
                    }.joinToString(" · "), if (item.flag("enabled")) "Активен" else "Отключён", onClick = if (id == user.id) null else {
                        { c.edit(accountDraft(page, value.employees, item)) }
                    })
                }
            }
            Screen.HISTORY -> HistoryPage(c, page, value)
            Screen.NOTES -> NotesPage(c, page, value)
            Screen.PLAN -> Unit
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LoadStatus(state: Load, refresh: () -> Unit) {
    if (state.running) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Hint(if (state.data == null) "Загружаем данные…" else "Обновляем…")
    }
    state.error?.let {
        Callout(it + if (state.data != null) " Показаны последние данные." else "", true)
        SoftButton("Повторить загрузку", action = refresh)
    }
}

internal fun employeeName(people: List<Record>, id: Long?) =
    people.firstOrNull { it.id() == id }?.text("name") ?: if (id == null) "Без привязки" else "Сотрудник №$id"

@Composable
internal fun Rows(items: List<Record>, empty: String, size: Int = 6, row: @Composable (Record) -> Unit) {
    Paged(items, empty, size) { shown -> shown.forEach { row(it) } }
}

@Composable
private fun Paged(items: List<Record>, empty: String, size: Int = 6, content: @Composable (List<Record>) -> Unit) {
    var page by remember(items.firstOrNull(), items.size) { mutableIntStateOf(0) }
    val count = (items.size + size - 1) / size
    if (items.isEmpty()) CardPanel { Hint(empty) } else {
        content(items.drop(page * size).take(size))
        if (count > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            IconControl("‹", "Предыдущая страница", page > 0) { page-- }
            Hint("${page + 1} из $count")
            IconControl("›", "Следующая страница", page < count - 1) { page++ }
        }
    }
}

@Composable
internal fun PlanPage(c: Controller, state: Load, current: Long = 0) {
    val user = c.account ?: return
    val runtime = c.runtime
    var picker by remember { mutableStateOf(false) }
    val today = runtime.now(c.zone).take(10)
    Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Title(if (c.mine) "Мой план" else "План производства", runtime.formatDate(c.day)) }
            IconControl("↻", "Обновить план", !state.running) { c.refresh(Page(Screen.PLAN)) }
        }
        CardPanel {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 560.dp
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!compact) IconControl("‹", "Предыдущий день") { c.selectDay(runtime.dateOffset(c.day, -1)) }
                    OutlinedButton(onClick = { picker = true }, modifier = Modifier.heightIn(min = 46.dp),
                        contentPadding = PaddingValues(horizontal = if (compact) 8.dp else 15.dp)) {
                        Text(if (c.day == today) "Сегодня" else runtime.formatDate(c.day), maxLines = 1)
                    }
                    if (!compact) IconControl("›", "Следующий день") { c.selectDay(runtime.dateOffset(c.day, 1)) }
                    Spacer(Modifier.weight(1f))
                    if (user.employee != null) {
                        FilterChip(!c.mine, { c.selectMine(false) }, label = { Text(if (compact) "Общий" else "Общий план") })
                        FilterChip(c.mine, { c.selectMine(true) }, label = { Text(if (compact) "Мой" else "Мой план") })
                    }
                    val people = state.data?.employees.orEmpty()
                    if (!c.mine && people.isNotEmpty()) {
                        val selection = c.employeeFilter?.toString().orEmpty()
                        val options = listOf(Option("", "Все сотрудники")) + people.map { Option(it.text("id"), it.text("name")) }
                        CompactPeopleFilter(selection, options, compact) { c.selectEmployee(it.toLongOrNull()) }
                    }
                }
            }
        }
        LoadStatus(state) { c.refresh(Page(Screen.PLAN)) }
        state.data?.let { value ->
            if (value.list.isEmpty()) CardPanel { Heading("На этот день сессий нет"); Hint("Выберите другую дату или измените фильтр.") }
            for ((code, title) in listOf("AGREED" to "Согласованные сессии", "PROPOSED" to "Ожидают согласия", "CANCELLED" to "Отменённые сессии")) {
                val list = value.list.filter { it.execution().text("status") == code }.sortedBy { it.execution().text("startTime") }
                if (list.isNotEmpty()) {
                    Heading("$title · ${list.size}")
                    Rows(list, "") { item ->
                        val session = item.execution()
                        val id = session.id()
                        val work = value.works[session.id("workId")]
                        val name = work?.text("title")?.takeIf(String::isNotBlank) ?: "Работа №${session.id("workId")}"
                        val crew = item.rows("participants").map { employeeName(value.employees, it.id("employeeId")) }.joinToString(", ")
                        RowCard("${session.period()}  $name", crew, if (current == id) "Открыта" else statusLabel(code)) {
                            if (id != null) c.open(Page(Screen.SESSION, id))
                        }
                    }
                }
            }
        }
    }
    if (picker) DateModal(runtime, c.day, { picker = false }) { date -> picker = false; c.selectDay(date) }
}

@Composable
private fun CompactPeopleFilter(value: String, options: List<Option>, compact: Boolean, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.value == value }?.label.orEmpty()
    val label = when {
        !compact -> selected
        value.isBlank() -> "Все"
        else -> selected.substringAfterLast(' ').take(8)
    }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 46.dp),
            contentPadding = PaddingValues(horizontal = if (compact) 7.dp else 12.dp)) { Text(label, maxLines = 1) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, onClick = { open = false; change(option.value) })
            }
        }
    }
}

@Composable
private fun OrdersPage(c: Controller, value: Content) {
    SoftButton("Новый заказ", primary = true) { c.edit(orderDraft(c.page)) }
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        FilterChip(!c.archived, { c.selectArchive(false) }, label = { Text("Открытые") })
        FilterChip(c.archived, { c.selectArchive(true) }, label = { Text("Архив") })
    }
    Paged(value.list, if (c.archived) "В архиве пока нет заказов." else "Открытых заказов пока нет.") { orders ->
        orders.forEach { order ->
            val id = order.id() ?: return@forEach
            CardPanel {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Открыть заказ") { c.open(Page(Screen.ORDER, id)) }.padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Heading(order.text("boatModel"))
                        Hint("Заказ №$id")
                        BadgeText(statusLabel(order.text("status")))
                    }
                    Column(Modifier.width(89.dp)) {
                        Hint("Срок")
                        Text(c.runtime.formatDate(order.text("deadline")), fontWeight = FontWeight.SemiBold)
                    }
                    Text("›")
                }
            }
        }
    }
}

@Composable
private fun OrderPage(c: Controller, page: Page, value: Content) {
    val order = value.item
    val closed = order.closed()
    val path = page.path
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        SoftButton("История") { c.open(Page(Screen.HISTORY, page.key, "$path/history")) }
        SoftButton("Заметки") { c.open(Page(Screen.NOTES, page.key, "$path/notes")) }
        if (!closed) {
            SoftButton("Изменить заказ") { c.edit(orderDraft(page, order)) }
            SoftButton("Отменить заказ") { c.edit(cancelDraft(page, "Отменить заказ", "Незавершённые работы и связанные будущие сессии будут отменены.")) }
        }
    }
    if (order.text("status") == "ACTIVE") {
        val ready = order.flag("readyForHandover")
        if (ready) CardPanel {
            val accepted = order.flag("customerAccepted")
            Heading(if (accepted) "Приёмка подтверждена" else "Готов к передаче")
            Hint(if (accepted) "Заказ можно завершить." else "Подтвердите приёмку после передачи лодки клиенту.")
            if (accepted) SoftButton("Завершить заказ", primary = true) {
                c.ask(Command.action("$path/complete", path, "Заказ перейдёт в архив.", "Заказ завершён.",
                    applied = { it.record().text("status") == "COMPLETED" }, archives = true))
            } else SoftButton("Подтвердить приёмку", primary = true) {
                c.ask(Command.action("$path/accept", path, "Лодка передана клиенту, клиент подтвердил приёмку.",
                    "Приёмка подтверждена.", applied = { it.record().flag("customerAccepted") }))
            }
        } else Hint("Заказ можно передать после закрытия всех работ.")
    }
    if (closed) Callout(order.text("cancelReason").ifBlank { "Заказ в архиве." })
    if (!closed) {
        Heading("Работы")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Добавить работу", primary = true) { c.edit(workDraft(page, page.key, value.stages)) }
            SoftButton("Добавить этап") { c.edit(textDraft(page, "Название этапа", "$path/stages", "name", "Плоская группа работ, например «Сборка».")) }
        }
        Rows(value.list, "Добавьте первую работу для планирования.") { work ->
            RowCard(work.text("title"), "${work.text("stage")} · участников от ${work.text("minParticipants")}", statusLabel(work.text("status"))) {
                work.id()?.let { c.open(Page(Screen.WORK, it)) }
            }
        }
    }
    CardPanel {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading("Параметры заказа"); BadgeText(statusLabel(order.text("status")))
        }
        Hint("Срок · ${c.runtime.formatDate(order.text("deadline"))}")
        Hint("Источник · ${order.text("source")}")
        if (order.text("configuration").isNotBlank()) Text(order.text("configuration"))
        if (order.text("description").isNotBlank()) Hint(order.text("description"))
        order.text("configurationFilename").takeIf(String::isNotBlank)?.let { filename ->
            SoftButton("Скачать $filename", enabled = !c.busy) { c.download("$path/configuration-document", filename) }
        }
    }
    CardPanel {
        Heading("Отзыв клиента")
        Text(order.text("feedback").ifBlank { if (order.flag("suggestFeedback")) "Можно запросить отзыв клиента." else "Отзыва пока нет." })
        SoftButton(if (order.text("feedback").isBlank()) "Добавить отзыв" else "Изменить отзыв") {
            c.edit(textDraft(page, "Отзыв клиента", "$path/feedback", "feedback", "Запишите отзыв клиента. Поле можно очистить.", order.text("feedback"), true))
        }
    }
}

@Composable
private fun WorkPage(c: Controller, page: Page, value: Content) {
    val user = c.account ?: return
    val work = value.item
    val open = !work.closed()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (user.orders) work.id("orderId")?.let { id ->
            SoftButton("Заказ №$id") { c.open(Page(Screen.ORDER, id)) }
        }
        SoftButton("История") { c.open(Page(Screen.HISTORY, page.key, "${page.path}/history")) }
        SoftButton("Заметки") { c.open(Page(Screen.NOTES, page.key, "${page.path}/notes")) }
        if (open && user.orders) {
            SoftButton("Изменить работу") { c.edit(workDraft(page, requireNotNull(work.id("orderId")), value.stages, work)) }
            SoftButton("Отменить работу") { c.edit(cancelDraft(page, "Отменить работу", "Будущие сессии отменятся. Сохранённые результаты останутся в истории.")) }
        }
        if (open && user.planning && user.employee != null) SoftButton("Предложить сессию", primary = true) {
            c.edit(sessionDraft(page, user, work, c.day))
        }
    }
    CardPanel {
        BadgeText(statusLabel(work.text("status")))
        Text(work.text("stage"))
        Hint("Участников от ${work.text("minParticipants")}")
        if (work.text("deadline").isNotBlank()) Hint("Срок · ${c.runtime.formatDate(work.text("deadline"))}")
        if (work.text("description").isNotBlank()) Text(work.text("description"))
    }
    Heading("Сессии")
    val sessions = value.list.sortedBy { it.execution().text("date") + it.execution().text("startTime") }
    Paged(sessions, "Сессий пока нет.") { shown ->
        shown.groupBy { it.execution().text("date") }.forEach { (date, items) ->
            Hint(c.runtime.formatDate(date))
            items.forEach { item ->
                val itemData = item.execution()
                val crew = item.rows("participants").joinToString(", ") { employeeName(value.employees, it.id("employeeId")) }
                RowCard(itemData.period(), crew, statusLabel(itemData.text("status"))) {
                    itemData.id()?.let { c.open(Page(Screen.SESSION, it)) }
                }
            }
        }
    }
}

@Composable
private fun SessionPage(c: Controller, page: Page, value: Content) {
    val user = c.account ?: return
    val item = value.item.execution()
    val work = value.works.values.firstOrNull() ?: return
    val people = value.item.rows("participants")
    val mine = people.firstOrNull { user.employee != null && it.id("employeeId") == user.employee }
    val status = item.text("status")
    val proposed = status == "PROPOSED"
    val agreed = status == "AGREED"
    val closed = status == "CANCELLED"
    val past = "${item.text("date")}T${item.text("endTime")}" <= c.runtime.now(c.zone)
    val report = value.report
    val path = page.path
    BadgeText(statusLabel(status))
    CardPanel {
        Heading("Расписание")
        Text("${c.runtime.formatDate(item.text("date"))} · ${item.period()}")
        item.text("cancelReason").takeIf(String::isNotBlank)?.let { Callout(it) }
    }
    CardPanel {
        Heading("Участники · ${people.size}")
        Column(Modifier.heightIn(max = 195.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            people.forEach { person ->
                val id = person.id("employeeId")
                val answer = when (person.text("accepted")) {
                    "true" -> "Подтверждено"
                    "false" -> "Отказ"
                    else -> "Ждём ответ"
                }
                RowCard(employeeName(value.employees, id), label = answer,
                    onClick = if (id != null && (user.orders || user.planning)) ({ c.open(Page(Screen.EMPLOYEE, id)) }) else null)
            }
        }
    }
    if (report != null) CardPanel {
        Heading(when (report.text("result")) {
            "WORKED" -> "Поработали"
            "COMPLETED" -> "Завершили"
            else -> "Не приступили"
        })
        Hint("${employeeName(value.employees, report.id("employeeId"))} · ${report.text("createdAt").replace('T', ' ').take(16)}")
        report.text("report").ifBlank { report.text("reason") }.takeIf(String::isNotBlank)?.let { Text(it) }
        if (value.comments.isNotEmpty()) {
            Heading("Комментарии")
            Rows(value.comments, "", size = 4) { comment ->
                RowCard(employeeName(value.employees, comment.id("employeeId")), comment.text("content"))
            }
        }
        if (mine?.flag("accepted") == true && report.id("employeeId") != user.employee) {
            SoftButton("Добавить комментарий") {
                c.edit(textDraft(page, "Комментарий", "$path/result/comments", "content", "Дополните сохранённый результат."))
            }
        }
    }
    val alternatives = c.conflicts.firstOrNull { it.id("executionId") == page.key }?.rows("alternatives").orEmpty()
    if (closed && !work.closed() && user.planning && user.employee != null && alternatives.isNotEmpty()) {
        CardPanel {
            Heading("Варианты нового времени")
            alternatives.forEach { slot ->
                SoftButton("${c.runtime.formatDate(slot.text("date"))} · ${slot.period()}", fill = true) {
                    c.edit(sessionDraft(page, user, work, c.day, value.item, slot))
                }
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!work.closed() && proposed && mine != null && mine.text("accepted").isEmpty()) {
            SoftButton("Принять приглашение", primary = true, enabled = !c.busy) {
                c.execute(Command.action("$path/responses", path, data = fields("employeeId" to user.employee, "accepted" to true),
                    applied = { value -> value.record().rows("participants").any { it.id("employeeId") == user.employee && it.flag("accepted") } }))
            }
            SoftButton("Отказаться", enabled = !c.busy) {
                c.ask(Command.action("$path/responses", path, "Отказ отменит сессию для всех участников.",
                    data = fields("employeeId" to user.employee, "accepted" to false), applied = { it.record().execution().text("status") == "CANCELLED" }))
            }
        }
        if (!work.closed() && agreed && report == null && mine?.flag("accepted") == true && user.employee != null) {
            if (past) SoftButton("Записать результат", primary = true) { c.edit(resultDraft(page, user.employee)) }
            else Hint("Результат можно записать после окончания сессии.")
        }
        SoftButton("Открыть работу") { work.id()?.let { c.open(Page(Screen.WORK, it)) } }
        if (user.planning && !closed && report == null) SoftButton("Отменить сессию") {
            c.edit(cancelDraft(page, "Отменить сессию", "Сессия уйдёт из плана. Работа и результаты других сессий сохранятся."))
        }
        if (user.planning && user.employee != null && !work.closed() && report == null) {
            SoftButton(if (closed) "Предложить новое время" else "Перенести сессию") { c.edit(sessionDraft(page, user, work, c.day, value.item)) }
        }
    }
}

@Composable
private fun NoticesPage(c: Controller, value: Content) {
    Rows(value.list, "Уведомлений пока нет.") { item ->
        CardPanel {
            Heading(item.text("message"))
            Hint(item.text("createdAt").replace('T', ' ').take(16))
            if (item.text("readAt").isBlank()) {
                SoftButton("Отметить прочитанным", enabled = !c.busy) {
                    val id = item.id()
                    c.execute(Command.action("/api/notifications/$id/read", "/api/notifications",
                        applied = { it.records().any { row -> row.id() == id && row.text("readAt").isNotBlank() } }))
                }
            } else Hint("Прочитано")
        }
    }
}

@Composable
private fun NotesPage(c: Controller, page: Page, value: Content) {
    SoftButton("Добавить заметку", primary = true) { c.edit(noteDraft(page, null)) }
    Rows(value.list, "Заметок пока нет.") { item ->
        val text = item.obj("text")
        CardPanel {
            Hint(text.text("type"))
            Heading(text.text("title"))
            Text(text.text("content"))
            SoftButton("Изменить заметку") { c.edit(noteDraft(page, item)) }
        }
    }
}

@Composable
private fun HistoryPage(c: Controller, page: Page, value: Content) {
    if (c.account?.admin == true) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FilterChip(!c.extended, { c.selectExtended(false) }, label = { Text("Производственная") })
            FilterChip(c.extended, { c.selectExtended(true) }, label = { Text("Расширенная") })
        }
    }
    Rows(value.list, "Событий пока нет.") { item ->
        CardPanel {
            Heading(item.text("details"))
            val actor = item.id("actorId")?.let { "Аккаунт №$it" } ?: "Система"
            Hint("${item.text("createdAt").replace('T', ' ').take(16)} · $actor")
            item.text("reason").takeIf(String::isNotBlank)?.let { Text("Причина: $it") }
            item.rows("changes").forEach { change ->
                val field = change.text("field").ifBlank { change.text("name") }
                Hint("$field · было: ${change.text("previous").ifBlank { "—" }} · стало: ${change.text("current").ifBlank { "—" }}")
            }
            if (page.context.contains("/orders/")) item.id("workId")?.let { id ->
                SoftButton("Открыть работу") { c.open(Page(Screen.WORK, id)) }
            }
        }
    }
}

@Composable
private fun AvailabilityPage(c: Controller, page: Page, value: Content, wide: Boolean) {
    val user = c.account ?: return
    val own = page.screen == Screen.AVAILABILITY && user.employee == page.key
    val runtime = c.runtime
    val today = runtime.now(c.zone).take(10)
    var single by remember(wide) { mutableStateOf(!wide) }
    val start = if (single) c.week else runtime.monday(c.week)
    val days = (0 until if (single) 1 else 7).map { runtime.dateOffset(start, it.toLong()) }
    val visible = value.list.filter { it.text("date") in days }.sortedBy { it.text("date") + it.text("startTime") }
    if (own) {
        SoftButton("Добавить интервал", primary = true) { c.edit(intervalDraft(page, c.week)) }
        if (c.conflicts.isNotEmpty()) CardPanel {
            Heading("Затронутые сессии")
            Rows(c.conflicts, "") { conflict ->
                RowCard("Сессия №${conflict.id("executionId")}", statusLabel(conflict.text("status"))) {
                    conflict.id("executionId")?.let { c.open(Page(Screen.SESSION, it, "alternatives")) }
                }
                val options = conflict.rows("alternatives")
                if ("alternativesAvailable" in conflict && !conflict.flag("alternativesAvailable")) Hint("Не удалось вычислить варианты времени. Интервал сохранён.")
                else if (options.isEmpty()) Hint("Подходящее время не найдено.")
                else options.forEach { slot -> Hint("${runtime.formatDate(slot.text("date"))} · ${slot.period()}") }
            }
        }
    } else Hint("Доступность сотрудника")
    CardPanel {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val step = if (single) 1L else 7L
                IconControl("‹", "Предыдущий период") { c.selectWeek(runtime.dateOffset(c.week, -step)) }
                Text(if (single) runtime.formatDate(start) else "${runtime.formatDate(start)} — ${runtime.formatDate(days.last())}")
                IconControl("›", "Следующий период") { c.selectWeek(runtime.dateOffset(c.week, step)) }
            }
            SoftButton("Сегодня") { c.selectWeek(today) }
            FilterChip(single, { single = true }, label = { Text("День") })
            FilterChip(!single, { single = false }, label = { Text("Неделя") })
        }
        WeekGrid(c, days, visible)
    }
    Heading("Интервалы")
    Rows(visible, "На выбранный период доступность не указана.") { interval ->
        CardPanel {
            Heading("${runtime.formatDate(interval.text("date"))} · ${interval.period()}")
            if (own) FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SoftButton("Изменить интервал") { c.edit(intervalDraft(page, c.week, interval)) }
                SoftButton("Удалить") {
                    val base = "/api/employees/${page.key}/availability"
                    val id = interval.id()
                    c.ask(Command("DELETE", "$base/$id", confirm = "Связанные сессии могут быть отменены, если вы больше не доступны.",
                        verifyPath = base, verified = { value -> value != null && value.records().none { it.id() == id } }, availability = true))
                }
            }
        }
    }
}

@Composable
private fun WeekGrid(c: Controller, days: List<String>, list: List<Record>) {
    fun minutes(value: String) = (value.take(2).toIntOrNull() ?: 0) * 60 + (value.drop(3).take(2).toIntOrNull() ?: 0)
    val first = minOf(list.minOfOrNull { minutes(it.text("startTime")) / 60 } ?: 8, 8)
    val last = maxOf(list.maxOfOrNull { (minutes(it.text("endTime")) + 59) / 60 } ?: 19, 19)
    val height = ((last - first) * 33).dp
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(49.dp)) {
            Box(Modifier.height(32.dp), contentAlignment = Alignment.CenterStart) { Hint("Время") }
            for (hour in first until last) Box(Modifier.height(33.dp)) { Hint("$hour:00") }
        }
        days.forEach { date ->
            Column(Modifier.width(if (days.size == 1) 185.dp else 104.dp).border(1.dp, Line)) {
                Box(Modifier.height(32.dp).fillMaxWidth().background(Soft), contentAlignment = Alignment.Center) {
                    Hint(c.runtime.formatDate(date))
                }
                Box(Modifier.height(height).fillMaxWidth()) {
                    Column {
                        repeat(last - first) {
                            HorizontalDivider(color = Line)
                            Spacer(Modifier.height(32.dp))
                        }
                    }
                    list.filter { it.text("date") == date }.forEach { interval ->
                        val top = (minutes(interval.text("startTime")) - first * 60) * 33 / 60f
                        val span = (minutes(interval.text("endTime")) - minutes(interval.text("startTime"))) * 33 / 60f
                        Box(Modifier.offset(y = top.dp).height(span.coerceAtLeast(1f).dp).fillMaxWidth().padding(horizontal = 3.dp)
                            .background(Color(0xFFE5E5E5), shape)) {
                            if (span >= 19f) Text(interval.period(), Modifier.padding(horizontal = 5.dp), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
