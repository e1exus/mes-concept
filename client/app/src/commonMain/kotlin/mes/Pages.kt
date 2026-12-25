package mes

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size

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
        if (c.canBack && !embedded) SoftButton("Назад", enabled = !c.busy, action = c::back)
        val value = state.data
        if (page.screen == Screen.SESSION) {
            CardPanel {
                if (value == null || state.error != null) LoadStatus(state) { c.refresh() }
                if (value != null) SessionPage(c, page, value, embedded)
                else if (embedded) SoftButton("Закрыть") { c.back() }
            }
            return@Column
        }
        val title = when (page.screen) {
            Screen.ORDER -> value?.item?.text("boatModel")
            Screen.WORK -> value?.item?.text("title")
            Screen.SESSION -> value?.works?.values?.firstOrNull()?.text("title")
            Screen.EMPLOYEE -> value?.item?.text("name")
            Screen.HISTORY -> if (page.context.isBlank()) "Журнал событий" else if (page.context.contains("/orders/")) "История заказа №${page.key}" else "История работы №${page.key}"
            Screen.AVAILABILITY -> "Моя доступность"
            else -> null
        }
        Title(title?.takeIf(String::isNotBlank) ?: page.screen.title)
        if (page.screen == Screen.ORDER && value != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BadgeText(value.item.statusName(true))
            Hint("№${page.key} · до ${c.runtime.formatDate(value.item.text("deadline"))}")
        }
        if (value == null || state.error != null) LoadStatus(state) { c.refresh() }
        if (value == null) return@Column

        when (page.screen) {
            Screen.ORDERS -> OrdersPage(c, value)
            Screen.ORDER -> OrderPage(c, page, value)
            Screen.WORK -> WorkPage(c, page, value)
            Screen.SESSION -> Unit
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
    var page by remember(items.firstOrNull()?.id(), items.size) { mutableIntStateOf(0) }
    val count = (items.size + size - 1) / size
    if (items.isEmpty()) CardPanel { Hint(empty) } else {
        content(items.drop(page * size).take(size))
        if (count > 1) Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            IconControl("‹", "Предыдущая страница", page > 0) { page-- }
            Hint("${page + 1} из $count")
            IconControl("›", "Следующая страница", page < count - 1) { page++ }
        }
    }
}

@Composable
internal fun PlanPage(c: Controller, state: Load, wide: Boolean = false) {
    val user = c.account ?: return
    val runtime = c.runtime
    var picker by remember { mutableStateOf(false) }
    val today = c.now.take(10)
    val selected = c.page.key.takeIf { c.planDetail }
    val data = state.data
    val statuses = listOf("Нужен результат", "Ваши приглашения", "Согласованные сессии", "Ожидают согласия",
        "Итоги", "Завершённые сессии", "Время прошло", "Отменены")
    val groups = if (data == null) emptyMap() else {
        data.list.filter { item ->
            val id = item.execution().id("workId")
            val title = data.works[id]?.text("title") ?: "Работа №$id"
            title.contains(c.planSearch.trim(), ignoreCase = true)
        }.groupBy { item ->
            val session = item.execution()
            val work = data.works[session.id("workId")]
            when {
                session.id() in data.results -> "Итоги"
                item.needsResult(c, work) -> "Нужен результат"
                session.text("status") == "AGREED" && session.ended(c) -> "Завершённые сессии"
                session.text("status") == "AGREED" -> "Согласованные сессии"
                session.text("status") != "PROPOSED" -> "Отменены"
                session.started(c) -> "Время прошло"
                item.rows("participants").any { it.id("employeeId") == c.account?.employee && it.text("accepted").isEmpty() } -> "Ваши приглашения"
                else -> "Ожидают согласия"
            }
        }
    }
    val statusFilters = mapOf("Все статусы" to statuses, "Актуальные" to statuses.take(4)) + statuses.associateWith { listOf(it) }
    val sections = statusFilters.getValue(c.planStatus).filter { it in groups }
    val detail = selected?.takeIf { id -> sections.any { groups.getValue(it).any { it.execution().id() == id } } }
    Column(verticalArrangement = Arrangement.spacedBy(if (wide) 24.dp else 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val size = (maxWidth.value / 10.8f).coerceIn(17f, 42f).sp
                Text("План производства", fontSize = size, lineHeight = size * 1.1f, letterSpacing = (-.045).em, fontWeight = FontWeight.Bold)
            }
            Text(runtime.dayTitle(c.day).replace(", ", "\n"), textAlign = androidx.compose.ui.text.style.TextAlign.End,
                color = Olive, fontWeight = FontWeight.SemiBold, fontSize = if (wide) 16.sp else 12.sp, lineHeight = if (wide) 21.sp else 16.sp)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().raised(19, large = true).padding(if (wide) 15.dp else 10.dp)) {
            val compact = maxWidth < 620.dp
            val short = maxWidth < 360.dp
            val dates = @Composable {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    IconControl("‹", "Предыдущий день") { c.selectDay(runtime.dateOffset(c.day, -1)) }
                    Box(if (compact) Modifier.weight(1f) else Modifier) {
                        SoftButton(if (c.day == today) "Сегодня" else runtime.formatDate(c.day), fill = compact) { picker = true }
                    }
                    IconControl("›", "Следующий день") { c.selectDay(runtime.dateOffset(c.day, 1)) }
                }
            }
            val people = @Composable {
                androidx.compose.animation.AnimatedVisibility(!c.mine,
                    enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                    val options = listOf(Option("", "Все сотрудники")) + data?.employees.orEmpty().map { Option(it.text("id"), it.text("name")) }
                    CompactPeopleFilter(c.employeeFilter?.toString().orEmpty(), options, compact) { c.selectEmployee(it.toLongOrNull()) }
                }
            }
            val filters = @Composable {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!compact) people()
                    if (user.employee != null) Segments(if (short) "Общий" else "Общий план", if (short) "Мой" else "Мой план", c.mine, select = c::selectMine)
                    if (compact) Spacer(Modifier.weight(1f))
                    if (compact) people()
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (compact) { dates(); filters() }
                else Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { dates(); filters() }
                BasicTextField(c.planSearch, { c.planSearch = it }, Modifier.fillMaxWidth().well().padding(horizontal = 12.dp),
                    singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
                    decorationBox = { field ->
                        Row(Modifier.heightIn(min = 45.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                if (c.planSearch.isEmpty()) Hint("Поиск по работам")
                                field()
                            }
                            if (c.planSearch.isNotEmpty()) IconControl("×", "Очистить поиск") { c.planSearch = "" }
                        }
                    })
                StatusTabs(c.planStatus, statusFilters.mapValues { (_, labels) ->
                    labels.sumOf { groups[it].orEmpty().size }
                }, wide) { c.planStatus = it }
            }
        }
        if (data == null || state.error != null) LoadStatus(state) { c.refresh(Page(Screen.PLAN)) }
        val schedule = @Composable {
            if (data != null) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                if (sections.isEmpty()) CardPanel {
                    Heading(when {
                        data.list.isEmpty() -> "На этот день сессий нет"
                        groups.isEmpty() -> "Работ не найдено"
                        c.planStatus == "Актуальные" -> "Актуальных сессий нет"
                        else -> "Нет сессий с таким статусом"
                    })
                    when {
                        groups.isNotEmpty() -> SoftButton("Все статусы (${groups.values.sumOf { it.size }})") { c.planStatus = "Все статусы" }
                        c.planSearch.isNotEmpty() -> SoftButton("Очистить поиск") { c.planSearch = "" }
                        !c.mine && c.employeeFilter != null -> SoftButton("Все сотрудники") { c.selectEmployee(null) }
                        else -> SoftButton("Следующий день") { c.selectDay(runtime.dateOffset(c.day, 1)) }
                    }
                }
                for (title in sections) {
                    val list = groups.getValue(title)
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Heading(title); BadgeText(list.size.toString())
                        }
                        Rows(list, "") { item ->
                            val work = data.works[item.execution().id("workId")]
                            SessionRow(c, item, data, work, selected)
                        }
                    }
                }
            }
        }
        if (wide && sections.isNotEmpty()) Split(schedule) {
            if (detail == null) CardPanel { Heading("Выберите сессию"); Hint("Здесь появятся время, состав и доступные действия.") }
            else key(detail) { PageView(c, true, true) }
        } else schedule()
    }
    if (picker) DateModal(c, c.day, onClose = { picker = false }) { date -> picker = false; c.selectDay(date) }
}

@Composable
private fun StatusTabs(selected: String, counts: Map<String, Int>, wide: Boolean, select: (String) -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val arrows = wide && scroll.maxValue > 0
    fun move(direction: Int) {
        scope.launch { scroll.animateScrollTo(scroll.value + direction * scroll.viewportSize * 2 / 3) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (arrows) IconControl("‹", "Предыдущие категории", scroll.canScrollBackward) { move(-1) }
        PrimaryScrollableTabRow(
            selectedTabIndex = counts.keys.indexOf(selected), modifier = Modifier.weight(1f),
            scrollState = scroll, edgePadding = 0.dp, containerColor = Color.Transparent, contentColor = Olive,
            divider = {},
        ) {
            counts.forEach { (status, count) ->
                val active = selected == status
                Tab(selected = active, onClick = { select(status) }) {
                    Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 10.dp),
                        Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        Text(status, color = if (active) Olive else Muted, fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                        Text(count.toString(), Modifier.background(if (active) Olive else Soft, RoundedCornerShape(12.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp), color = if (active) Color.White else Muted,
                            fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (arrows) IconControl("›", "Следующие категории", scroll.canScrollForward) { move(1) }
    }
}

private fun Record.started(c: Controller) = "${text("date")}T${text("startTime")}" <= c.now
private fun Record.ended(c: Controller) = "${text("date")}T${text("endTime")}" <= c.now
private fun Record.needsResult(c: Controller, work: Record?) =
    execution().text("status") == "AGREED" && execution().ended(c) && work?.closed() == false &&
        rows("participants").any { it.id("employeeId") == c.account?.employee && it.flag("accepted") }

@Composable
private fun ResultButton(c: Controller, session: Record, work: Record) {
    val employee = c.account?.employee ?: return
    val page = Page(Screen.SESSION, session.id() ?: return)
    SoftButton("Указать результат", primary = true, fill = true, enabled = !c.busy) {
        c.edit(resultDraft(page, employee, "${work.text("title")} · ${c.runtime.formatDate(session.text("date"))}, ${session.period()}"))
    }
}

@Composable
private fun MoreActions(label: String, fullWidth: Boolean = false, content: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    SoftButton(if (expanded) "Скрыть действия" else label, fill = fullWidth, subtle = fullWidth) { expanded = !expanded }
    androidx.compose.animation.AnimatedVisibility(expanded) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) { content() }
    }
}

@Composable
private fun SessionRow(c: Controller, item: Record, data: Content, work: Record?, selected: Long? = null) {
    val session = item.execution()
    val id = session.id() ?: return
    val crew = item.rows("participants")
    val mine = crew.firstOrNull { it.id("employeeId") == c.account?.employee }
    val status = session.text("status")
    val result = data.results[id]
    val needsResult = result == null && item.needsResult(c, work)
    val invited = status == "PROPOSED" && !session.started(c) && mine?.text("accepted") == "" && work?.closed() == false
    val badge = when {
        result != null -> "Итог · " + resultLabel(result.text("result"))
        status == "PROPOSED" && session.started(c) -> "Время прошло"
        status == "AGREED" && session.ended(c) -> "Без итога"
        status == "CANCELLED" -> "Отменена"
        else -> statusLabel(status)
    }
    val active = selected == id
    BoxWithConstraints(Modifier.fillMaxWidth().raised(17, if (active) Color(0xFFF3F6ED) else Paper)
        .then(if (active) Modifier.border(1.dp, Color(0xFF95A47D), RoundedCornerShape(17.dp)) else Modifier)
        .clickable(role = Role.Button) { c.open(Page(Screen.SESSION, id)) }) {
        if (active) Box(Modifier.matchParentSize().drawBehind { drawRect(Olive, size = Size(4.dp.toPx(), size.height)) })
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(47.dp)) {
                    Text(session.text("startTime").take(5), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Hint(session.text("endTime").take(5))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Heading(work?.text("title") ?: "Работа №${session.id("workId")}")
                    if (c.account?.orders == true) work?.id("orderId")?.let { number ->
                        val model = data.orders[number]?.text("boatModel")
                        Hint("Заказ №$number" + if (model.isNullOrEmpty()) "" else " · $model")
                    }
                    if (!needsResult && !invited) BadgeText(badge)
                }
                val avatars = @Composable {
                    crew.take(3).forEach { member ->
                        val employee = member.id("employeeId")
                        Initials(employeeName(data.employees, employee), employee, if (this@BoxWithConstraints.maxWidth < 400.dp) 23 else 27)
                    }
                    if (crew.size > 3) Hint("+${crew.size - 3}")
                }
                if (this@BoxWithConstraints.maxWidth < 315.dp || crew.size > 3 && this@BoxWithConstraints.maxWidth < 380.dp) Column { avatars() } else Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) { avatars() }
                NavigationIcon("›", 14, Muted)
            }
            if (needsResult && work != null) ResultButton(c, session, work)
            if (invited) SoftButton("Ответить на приглашение", primary = true, fill = true) { c.open(Page(Screen.SESSION, id)) }
        }
    }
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
        Row(Modifier.widthIn(max = if (compact) 108.dp else 178.dp).heightIn(min = 45.dp).well().clickable { open = true }.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            NavigationIcon("employees", 16, Olive)
            Text(label, Modifier.weight(1f, fill = false), fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            NavigationIcon("down", 13, Olive)
        }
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
    Segments("Открытые", "Архив", c.archived, select = c::selectArchive)
    Paged(value.list, if (c.archived) "В архиве пока нет заказов." else "Открытых заказов пока нет.") { orders ->
        orders.forEach { order ->
            val id = order.id() ?: return@forEach
            CardPanel {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Открыть заказ") { c.open(Page(Screen.ORDER, id)) }.padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Heading(order.text("boatModel"))
                        Hint("Заказ №$id")
                        BadgeText(order.statusName(true))
                    }
                    Column(Modifier.width(89.dp)) {
                        Hint("Срок")
                        Text(c.runtime.formatDate(order.text("deadline")), fontWeight = FontWeight.SemiBold)
                    }
                    NavigationIcon("›", 14, Muted)
                }
            }
        }
    }
}

@Composable
private fun CardTabs(page: Page, first: String): Int {
    var tab by remember(page) { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().well().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf(first, "Детали", "Заметки").forEachIndexed { index, label ->
            Box(Modifier.weight(1f).then(if (tab == index) Modifier.raised(10, Color.White) else Modifier)
                .heightIn(min = 42.dp).clickable(role = Role.Tab) { tab = index }, contentAlignment = Alignment.Center) {
                Text(label, color = if (tab == index) Ink else Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    return tab
}

@Composable
private fun OrderPage(c: Controller, page: Page, value: Content) {
    val order = value.item
    val closed = order.closed()
    val path = page.path
    val tab = CardTabs(page, "Работы")
    if (tab == 2) {
        NotesPage(c, Page(Screen.NOTES, page.key, "$path/notes"), Content(list = value.notes))
        return
    }
    if (tab == 1) {
        CardPanel {
            Heading("Параметры заказа")
            Hint("Источник · ${order.text("source")}")
            if (order.text("configuration").isNotBlank()) Text(order.text("configuration"))
            if (order.text("description").isNotBlank()) Hint(order.text("description"))
            order.text("configurationFilename").takeIf(String::isNotBlank)?.let { filename ->
                SoftButton("Скачать $filename", enabled = !c.busy) { c.download("$path/configuration-document", filename) }
            }
        }
        MoreActions("Действия с заказом") {
            SoftButton("История") { c.open(Page(Screen.HISTORY, page.key, "$path/history")) }
            if (!closed) {
                SoftButton("Изменить заказ") { c.edit(orderDraft(page, order)) }
                SoftButton("Отменить заказ") { c.edit(cancelDraft(page, "Отменить заказ", "Незавершённые работы и связанные будущие сессии будут отменены.")) }
            }
        }
        CardPanel {
            Heading("Отзыв клиента")
            Text(order.text("feedback").ifBlank { if (order.flag("suggestFeedback")) "Можно запросить отзыв клиента." else "Отзыва пока нет." })
            SoftButton(if (order.text("feedback").isBlank()) "Добавить отзыв" else "Изменить отзыв") {
                c.edit(textDraft(page, "Отзыв клиента", "$path/feedback", "feedback", "Запишите отзыв клиента. Поле можно очистить.", order.text("feedback"), true))
            }
        }
        return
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
    val groups = value.list.groupBy { it.text("stage") }
    val stages = (value.stages.map { it.text("name") } + groups.keys).distinct()
    fun progress(works: List<Record>): String {
        val cancelled = works.count { it.text("status") == "CANCELLED" }
        val done = works.count { it.text("status") == "COMPLETED" }
        return if (cancelled > 0 && cancelled == works.size) "Все отменены" else "$done/${works.size - cancelled}"
    }
    if (stages.isEmpty()) CardPanel {
        Heading(if (closed) "Этапов нет" else "С чего начнём?")
        if (!closed) {
            Hint("Создайте первый этап. Работы можно добавить позже.")
            SoftButton("Добавить этап", primary = true, fill = true) { c.edit(stageDraft(page, value.stages)) }
        }
    } else {
        if (!closed) SoftButton("Добавить этап", fill = true) { c.edit(stageDraft(page, value.stages)) }
        if (value.list.isNotEmpty()) Hint("Работы · ${progress(value.list)}")
        stages.forEachIndexed { index, stage ->
            key(stage) {
                val works = groups[stage].orEmpty()
                var expanded by remember { mutableStateOf(works.isEmpty() || works.any { !it.closed() }) }
                CardPanel {
                    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { expanded = !expanded },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BadgeText((index + 1).toString())
                        Box(Modifier.weight(1f)) { Heading(stage) }
                        Hint(if (works.isEmpty()) "Нет работ" else progress(works))
                        NavigationIcon(if (expanded) "down" else "›", 14, Muted)
                    }
                    if (expanded) {
                        if (works.isEmpty()) Hint("Здесь пока нет работ.")
                        else Paged(works, "", 6) { shown ->
                            shown.forEach { work ->
                                HorizontalDivider(color = Line)
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                                    work.id()?.let { c.open(Page(Screen.WORK, it)) }
                                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Text(work.text("title"), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    BadgeText(work.statusName())
                                    NavigationIcon("›", 14, Muted)
                                }
                            }
                        }
                        if (!closed) SoftButton("Добавить работу", primary = works.isEmpty(), fill = true) {
                            c.edit(workDraft(page, page.key, value.stages, stage = stage))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkPage(c: Controller, page: Page, value: Content) {
    val user = c.account ?: return
    val work = value.item
    val open = !work.closed()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BadgeText(work.statusName())
        Hint(work.text("stage"))
    }
    when (CardTabs(page, "Сессии")) {
        0 -> {
            if (open && user.planning && user.employee != null) SoftButton("Предложить сессию", primary = true, fill = true) {
                c.edit(sessionDraft(page, user, work, c.day))
            }
            CardPanel {
                val sessions = value.list.sortedBy { it.execution().text("date") + it.execution().text("startTime") }
                Paged(sessions, "Сессий пока нет.") { shown ->
                    shown.groupBy { it.execution().text("date") }.forEach { (date, items) ->
                        Hint(c.runtime.formatDate(date))
                        items.forEach { SessionRow(c, it, value, work) }
                    }
                }
            }
        }
        1 -> {
            CardPanel {
                Heading("О работе")
                Hint("Участников от ${work.text("minParticipants")}")
                if (work.text("deadline").isNotBlank()) Hint("Срок · ${c.runtime.formatDate(work.text("deadline"))}")
                if (work.text("description").isNotBlank()) Text(work.text("description"))
            }
            MoreActions("Действия с работой") {
                if (user.orders) work.id("orderId")?.let { id ->
                    SoftButton("Заказ №$id") { c.open(Page(Screen.ORDER, id)) }
                }
                SoftButton("История") { c.open(Page(Screen.HISTORY, page.key, "${page.path}/history")) }
                if (open && user.orders) {
                    SoftButton("Изменить работу") { c.edit(workDraft(page, requireNotNull(work.id("orderId")), value.stages, work)) }
                    SoftButton("Отменить работу") { c.edit(cancelDraft(page, "Отменить работу", "Будущие сессии отменятся. Сохранённые результаты останутся в истории.")) }
                }
            }
        }
        2 -> NotesPage(c, Page(Screen.NOTES, page.key, "${page.path}/notes"), Content(list = value.notes))
    }
}

@Composable
private fun SessionPage(c: Controller, page: Page, value: Content, embedded: Boolean) {
    val user = c.account ?: return
    val item = value.item.execution()
    val work = value.works.values.firstOrNull() ?: return
    val people = value.item.rows("participants")
    val mine = people.firstOrNull { user.employee != null && it.id("employeeId") == user.employee }
    val status = item.text("status")
    val proposed = status == "PROPOSED"
    val agreed = status == "AGREED"
    val closed = status == "CANCELLED"
    val past = item.ended(c)
    val report = value.report
    val path = page.path
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BadgeText(if (closed) "Отменена" else statusLabel(status))
        if (embedded) IconControl("×", "Закрыть карточку сессии", !c.busy) { c.back() }
    }
    Text(work.text("title"), fontSize = 25.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
    if (user.orders) work.id("orderId")?.let { order ->
        val model = c.state(Page(Screen.PLAN)).data?.orders?.get(order)?.text("boatModel")
        Hint("Заказ №$order" + if (model.isNullOrBlank()) "" else " · $model")
    }
    Heading("Расписание")
    Row(Modifier.fillMaxWidth().well().padding(11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Дата" to c.runtime.formatDate(item.text("date")), "Время" to item.period()).forEach { (key, text) ->
            Column(Modifier.weight(1f)) {
                Hint(key)
                Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    item.text("cancelReason").takeIf(String::isNotBlank)?.let { Callout(it) }
    if (report != null) CardPanel {
        Heading("Итог · " + when (report.text("result")) {
            "WORKED" -> "Поработали"
            "COMPLETED" -> "Завершили"
            else -> "Не приступили"
        })
        Hint("${employeeName(value.employees, report.id("employeeId"))} · ${c.runtime.timestamp(report.text("createdAt"), c.zone)}")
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
        .filter { "${it.text("date")}T${it.text("startTime")}" > c.now }
    if ((closed || proposed) && !work.closed() && user.planning && user.employee != null && alternatives.isNotEmpty()) {
        CardPanel {
            Heading("Варианты нового времени")
            alternatives.forEach { slot ->
                SoftButton("${c.runtime.formatDate(slot.text("date"))} · ${slot.period()}", fill = true) {
                    c.edit(sessionDraft(page, user, work, c.day, value.item, slot))
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!work.closed() && proposed && !item.started(c) && mine != null && mine.text("accepted").isEmpty()) {
            SoftButton("Принять приглашение", primary = true, fill = true, enabled = !c.busy) {
                c.ask(Command.action("$path/responses", path, "Принять приглашение на ${c.runtime.formatDate(item.text("date"))}, ${item.period()}? Изменить ответ будет нельзя.", data = fields("employeeId" to user.employee, "accepted" to true),
                    applied = { value -> value.record().rows("participants").any { it.id("employeeId") == user.employee && it.flag("accepted") } }))
            }
            SoftButton("Отказаться", fill = true, enabled = !c.busy) {
                c.ask(Command.action("$path/responses", path, "Отказ отменит сессию для всех участников.",
                    data = fields("employeeId" to user.employee, "accepted" to false), applied = { it.record().execution().text("status") == "CANCELLED" }))
            }
        }
        if (agreed && report == null && !work.closed()) {
            when {
                mine?.flag("accepted") != true -> Hint("Итог укажет один из участников сессии.")
                past -> ResultButton(c, item, work)
                else -> Hint("Указать результат можно ${c.runtime.formatDate(item.text("date"))} после ${item.text("endTime").take(5)}.")
            }
        }
        if (proposed && item.started(c)) Hint("Время начала прошло. Для согласования нужна новая дата или время.")
    }
    HorizontalDivider(color = Line)
    Heading("Участники · ${people.size}")
    Column(Modifier.heightIn(max = 195.dp).verticalScroll(rememberScrollState())) {
        people.forEach { person ->
            val id = person.id("employeeId")
            val name = employeeName(value.employees, id)
            val answer = when (person.text("accepted")) {
                "true" -> "✓ Подтверждено"
                "false" -> "Отказ"
                else -> "Ждём ответ"
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
                .clickable(enabled = id != null && (user.orders || user.planning)) { id?.let { c.open(Page(Screen.EMPLOYEE, it)) } },
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Initials(name, id)
                BoxWithConstraints(Modifier.weight(1f)) {
                    val label = @Composable { Text(name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                    val state = @Composable { if (!closed) Text(answer, fontSize = 11.sp, color = if (person.flag("accepted")) Olive else Muted) }
                    if (maxWidth < 244.dp) Column { label(); state() }
                    else Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { label() }; state()
                    }
                }
            }
            HorizontalDivider(color = Line)
        }
    }
    SoftButton("Открыть работу", fill = true) { work.id()?.let { c.open(Page(Screen.WORK, it)) } }
    if (user.planning && report == null && (!closed || !work.closed() && user.employee != null)) MoreActions("Управление сессией", fullWidth = true) {
        if (user.employee != null && !work.closed()) {
            SoftButton(if (closed) "Предложить новое время" else "Перенести сессию", fill = true) { c.edit(sessionDraft(page, user, work, c.day, value.item)) }
        }
        if (!closed) SoftButton("Отменить сессию", fill = true) {
            c.edit(cancelDraft(page, "Отменить сессию", "Сессия уйдёт из плана. Работа и результаты других сессий сохранятся."))
        }
    }
}

@Composable
private fun NoticesPage(c: Controller, value: Content) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { Hint(if (c.unread == 0) "Нет новых" else "Новых · ${c.unread}") }
        SoftButton("Прочитать все", enabled = c.unread > 0 && !c.readingNotices && !c.state().running, action = c::readAllNotices)
    }
    Rows(value.list, "Уведомлений пока нет.") { item ->
        val fresh = item.text("readAt").isBlank()
        val id = item.id()
        Row(Modifier.fillMaxWidth().raised(16, if (fresh) Color(0xFFF4F7EF) else Paper)
            .clickable(enabled = fresh && id != null, onClickLabel = "Отметить прочитанным") { id?.let(c::readNotice) }
            .padding(15.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.padding(top = 6.dp).size(9.dp).background(if (fresh) Olive else Color.Transparent, RoundedCornerShape(50)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(item.text("message"), color = if (fresh) Ink else Muted, fontWeight = if (fresh) FontWeight.SemiBold else FontWeight.Normal)
                Hint(c.runtime.timestamp(item.text("createdAt"), c.zone) + if (fresh) " · Новое" else " · Прочитано")
            }
        }
    }
}

@Composable
private fun NotesPage(c: Controller, page: Page, value: Content) {
    CardPanel {
        Heading("Заметки")
        SoftButton("Добавить заметку") { c.edit(noteDraft(page, null)) }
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
}

private val resultEvent = Regex("""^Выполнение (\d+): (WORKED|COMPLETED|NOT_STARTED)\. Сотрудник: (\d+)\. Отчёт: """)

private fun historyTitle(details: String): String {
    if (details.startsWith("Создано уведомление ")) {
        val subject = when (details.substringAfterLast(": ")) {
            "RESULT_REQUEST" -> "Нужен результат сессии"
            "RESULT_REMINDER" -> "Напоминание о результате"
            "FEEDBACK_REMINDER" -> "Запрос отзыва"
            "EXECUTION_INVITED" -> "Приглашение на сессию"
            "EXECUTION_AGREED" -> "Сессия согласована"
            "EXECUTION_CANCELLED" -> "Сессия отменена"
            else -> return details
        }
        return details.substringBefore(": ") + " · " + subject
    }
    val event = resultEvent.find(details) ?: return details
    val (id, result, employee) = event.destructured
    val text = details.removePrefix(event.value).removeSuffix(". Причина: ").removePrefix(". Причина: ")
    return listOf("Сессия №$id", resultLabel(result), "Сотрудник №$employee", text)
        .filter { it.isNotBlank() }.joinToString(" · ")
}

private val historyFields = mapOf(
    "order.status" to "Статус заказа", "work.status" to "Статус работы", "status" to "Статус",
    "stage" to "Этап", "title" to "Название", "type" to "Тип", "content" to "Текст",
    "description" to "Описание", "deadline" to "Срок", "minParticipants" to "Минимум участников",
    "accepted" to "Согласие", "customerAccepted" to "Приёмка", "feedback" to "Отзыв",
    "configuration" to "Конфигурация", "configurationDocument" to "Документ",
    "configurationFilename" to "Имя файла", "date" to "Дата", "startTime" to "Начало", "endTime" to "Окончание",
)

@Composable
private fun HistoryPage(c: Controller, page: Page, value: Content) {
    if (c.account?.admin == true) {
        Segments("Производственная", "Расширенная", c.extended, select = c::selectExtended)
    }
    var expanded by remember(page) { mutableStateOf<Long?>(null) }
    Paged(value.list.asReversed(), "Событий пока нет.", 9) { events ->
        events.groupBy { c.runtime.timestamp(it.text("createdAt"), c.zone).take(10) }.forEach { (date, items) ->
            Heading(date)
            CardPanel {
                items.forEachIndexed { index, item ->
                    val id = item.id()
                    val open = expanded == id
                    val order = item.id("orderId")?.let { "Заказ №$it" }
                    val work = item.id("workId")?.let { "Работа №$it" }
                    if (index > 0) HorizontalDivider(color = Line)
                    Row(Modifier.fillMaxWidth().clickable { expanded = if (open) null else id }.heightIn(min = 46.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.runtime.timestamp(item.text("createdAt"), c.zone).takeLast(5), color = Olive, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(historyTitle(item.text("details")), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp)
                            val context = listOfNotNull(order, work).joinToString(" · ")
                            if (context.isNotBlank()) Hint(context)
                        }
                        NavigationIcon(if (open) "down" else "›", 14, Muted)
                    }
                    if (open) Column(Modifier.fillMaxWidth().well().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Hint(item.id("actorId")?.let { "Аккаунт №$it" } ?: "Система")
                        item.text("reason").takeIf(String::isNotBlank)?.let { Text("Причина · $it") }
                        item.rows("changes").forEach { change ->
                            val field = change.text("field").ifBlank { change.text("name") }
                            fun display(key: String): String {
                                val raw = change.text(key).ifBlank { return "—" }
                                return when (field) {
                                    "status", "order.status", "work.status" -> statusLabel(raw)
                                    "accepted", "customerAccepted" -> when (raw) { "true" -> "Да"; "false" -> "Нет"; else -> raw }
                                    else -> raw
                                }
                            }
                            Text(historyFields[field] ?: field, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Hint("${display("previous")} → ${display("current")}")
                        }
                        if (page.context.contains("/orders/")) item.id("workId")?.let { id ->
                            SoftButton("Открыть работу") { c.open(Page(Screen.WORK, id)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AvailabilityPage(c: Controller, page: Page, value: Content, wide: Boolean) {
    val user = c.account ?: return
    val own = page.screen == Screen.AVAILABILITY && user.employee == page.key
    val runtime = c.runtime
    val today = c.now.take(10)
    var single by remember(wide) { mutableStateOf(!wide) }
    val start = if (single) c.week else runtime.monday(c.week)
    val days = (0 until if (single) 1 else 7).map { runtime.dateOffset(start, it.toLong()) }
    val visible = value.list.filter { it.text("date") in days }.sortedBy { it.text("date") + it.text("startTime") }
    var intervals by remember(page) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 380.dp
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (own) SoftButton(if (compact) "+ Интервал" else "Добавить интервал", primary = true) {
                    c.edit(intervalDraft(page, maxOf(c.week, today)))
                } else Hint("Доступность сотрудника")
            }
            Segments("График", "Интервалы", intervals) { intervals = it }
        }
    }
    if (own) {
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
    }
    var picker by remember { mutableStateOf(false) }
    if (picker) DateModal(c, c.week, onClose = { picker = false }) { date -> c.selectWeek(date); picker = false }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 500.dp
        val tiny = maxWidth < 355.dp
        val step = if (single) 1L else 7L
        fun short(date: String) = date.takeLast(2) + "." + date.substring(5, 7)
        val label = when {
            single && start == today -> "Сегодня"
            single && compact -> short(start)
            single -> runtime.formatDate(start)
            compact && start.take(7) == days.last().take(7) -> start.takeLast(2) + "–" + short(days.last())
            compact -> short(start) + "–" + short(days.last())
            else -> "${runtime.formatDate(start)} – ${runtime.formatDate(days.last())}"
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (tiny) 4.dp else 7.dp)) {
            IconControl("‹", "Предыдущий период") { c.selectWeek(runtime.dateOffset(c.week, -step)) }
            Row(Modifier.weight(1f).heightIn(min = 44.dp).raised().clickable(role = Role.Button) { picker = true },
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                if (!compact || (!tiny && label.length <= 8)) NavigationIcon("plan", 15, Olive)
                Text(label, fontWeight = FontWeight.SemiBold, fontSize = if (tiny) 11.sp else 13.sp, maxLines = 1)
            }
            IconControl("›", "Следующий период") { c.selectWeek(runtime.dateOffset(c.week, step)) }
            Row(Modifier.well().padding(3.dp)) {
                listOf("День", "Неделя").forEachIndexed { index, text ->
                    val active = single == (index == 0)
                    Box((if (active) Modifier.raised(10, Color.White) else Modifier).heightIn(min = 40.dp)
                        .clickable(role = Role.RadioButton) { single = index == 0 }.padding(horizontal = if (tiny) 5.dp else 9.dp),
                        contentAlignment = Alignment.Center) {
                        Text(text, color = if (active) Ink else Muted, fontSize = if (tiny) 11.sp else 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
    if (!intervals) {
        if (own && visible.any { !it.ended(c) }) Hint("Тяните за точки, чтобы изменить время. Для переноса удерживайте карточку.")
        Column(Modifier.fillMaxWidth().raised(18).padding(10.dp)) { WeekGrid(c, days, visible, own) }
        return
    }
    Rows(visible, "На выбранный период доступность не указана.") { interval ->
        CardPanel {
            Heading("${runtime.formatDate(interval.text("date"))} · ${interval.period()}")
            if (own && !interval.ended(c)) FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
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

private fun minutes(value: String) = value.take(2).toInt() * 60 + value.substring(3, 5).toInt()
private fun clockTime(minutes: Int) = (minutes / 60).toString().padStart(2, '0') + ":" + (minutes % 60).toString().padStart(2, '0')

private enum class Handle { Start, End }

private data class IntervalMove(val source: Record, val day: Int, val start: Int, val end: Int, val finger: Float, val handle: Handle? = null)

private fun IntervalMove.problem(c: Controller, date: String, list: List<Record>): String? {
    val now = c.runtime.now(c.zone)
    if ("${date}T${clockTime(end)}" <= now || handle != Handle.End && "${date}T${clockTime(start)}" <= now) return "Время уже прошло"
    if (list.any { it.id() != source.id() && it.text("date") == date &&
        start < minutes(it.text("endTime")) && end > minutes(it.text("startTime")) }) return "Пересечение интервалов"
    return null
}

private fun IntervalMove.drop(c: Controller, date: String, list: List<Record>) {
    if (date == source.text("date") && start == minutes(source.text("startTime")) && end == minutes(source.text("endTime"))) return
    problem(c, date, list)?.let { c.message(it); return }
    val draft = intervalDraft(c.page, date, source)
    draft.update("date", date)
    draft.update("startTime", clockTime(start))
    draft.update("endTime", clockTime(end))
    val command = draft.command(c.runtime, c.runtime.now(c.zone)) ?: return
    val target = "${c.runtime.formatDate(date)} · ${clockTime(start)}–${clockTime(end)}"
    val question = if (handle == null) "Перенести интервал на $target?" else "Изменить время интервала?\n$target"
    val warning = if (command.confirm == null) "" else "\nСессии вне новой доступности могут быть отменены."
    c.ask(command.copy(confirm = question + warning, success = "Доступность обновлена · $target"))
}

@Composable
private fun WeekGrid(c: Controller, days: List<String>, list: List<Record>, own: Boolean) {
    val scroll = LocalPageScroll.current
    val density = LocalDensity.current
    var preview by remember(days, list) { mutableStateOf<(() -> IntervalMove)?>(null) }
    val height = (24 * 33).dp
    val shape = RoundedCornerShape(8.dp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val dayWidth = (maxWidth - 49.dp) / days.size
        val dayPx = with(density) { dayWidth.toPx() }
        val hourPx = with(density) { 33.dp.toPx() }
        var topEdge by remember { mutableFloatStateOf(0f) }
        var bottomEdge by remember { mutableFloatStateOf(0f) }
        val move = preview?.invoke()
        val edge = when {
            move == null -> 0
            move.finger < topEdge + hourPx -> -1
            move.finger > bottomEdge - hourPx -> 1
            else -> 0
        }
        LaunchedEffect(edge, move?.source) {
            if (edge == 0) return@LaunchedEffect
            var previous = withFrameNanos { it }
            while (true) {
                val frame = withFrameNanos { it }
                val distance = edge * hourPx * ((frame - previous) / 1e9f).coerceAtMost(.05f) * 5
                if (scroll.scrollBy(distance) == 0f) break
                previous = frame
            }
        }
        Row(Modifier.fillMaxWidth().onGloballyPositioned {
            val bounds = it.boundsInWindow()
            val origin = it.positionInWindow().y
            topEdge = bounds.top - origin
            bottomEdge = bounds.bottom - origin
        }) {
            Column(Modifier.width(49.dp)) {
                Box(Modifier.height(32.dp), contentAlignment = Alignment.CenterStart) { Hint("Время") }
                for (hour in 0..23) Box(Modifier.height(33.dp)) { Hint("${hour.toString().padStart(2, '0')}:00") }
            }
            days.forEachIndexed { index, date ->
                Column(Modifier.width(dayWidth).border(1.dp, Line)) {
                    Box(Modifier.height(32.dp).fillMaxWidth().background(Soft), contentAlignment = Alignment.Center) {
                        if (dayWidth >= 91.dp) Hint(c.runtime.formatDate(date))
                        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")[index], color = Muted, fontSize = 10.sp, lineHeight = 12.sp)
                            Text(date.takeLast(2), fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(Modifier.height(height).fillMaxWidth()) {
                        Column {
                            repeat(24) {
                                HorizontalDivider(color = Line)
                                Spacer(Modifier.height(32.dp))
                            }
                        }
                    }
                }
            }
        }
        list.forEach { interval ->
            val day = days.indexOf(interval.text("date"))
            val start = minutes(interval.text("startTime"))
            val duration = minutes(interval.text("endTime")) - start
            val span = duration * 33f / 60
            val enabled = own && !interval.ended(c)
            val moving = move?.source == interval
            fun drag(handle: Handle? = null): Modifier = Modifier.pointerInput(interval, days, dayPx, list, handle) {
                var delta by mutableStateOf(Offset.Zero)
                var origin = 0f
                var initialScroll = 0
                fun target(): IntervalMove {
                    val y = delta.y + (scroll.value - initialScroll)
                    val shift = (y * 4 / hourPx).roundToInt() * 15
                    val end = start + duration
                    val minimum = minOf(duration, 15)
                    if (handle == Handle.Start) return IntervalMove(interval, day, (start + shift).coerceIn(0, end - minimum), end, origin + y, handle)
                    if (handle == Handle.End) return IntervalMove(interval, day, start, (end + shift).coerceIn(start + minimum, 1439), origin + y, handle)
                    val time = (start + shift).coerceIn(0, 1439 - duration)
                    val column = (day + (delta.x / dayPx).roundToInt()).coerceIn(days.indices)
                    return IntervalMove(interval, column, time, time + duration, origin + y)
                }
                fun begin(y: Float) {
                    initialScroll = scroll.value
                    origin = 32.dp.toPx() + start * hourPx / 60 + y
                    delta = Offset.Zero
                    preview = ::target
                }
                fun finish() {
                    if (delta != Offset.Zero) target().let { it.drop(c, days[it.day], list) }
                    preview = null
                }
                try {
                    if (handle == null) detectDragGesturesAfterLongPress(
                        onDragStart = { begin(it.y) },
                        onDrag = { change, amount -> change.consume(); delta += amount },
                        onDragCancel = { preview = null },
                        onDragEnd = ::finish,
                    ) else awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        c.resizingInterval = true
                        try {
                            begin(if (handle == Handle.Start) 0f else span.dp.toPx())
                            while (true) {
                                val change = awaitPointerEvent().changes.singleOrNull() ?: break
                                if (change.id != down.id || change.isConsumed) break
                                change.consume()
                                delta = change.position - down.position
                                if (!change.pressed) {
                                    finish()
                                    break
                                }
                            }
                        } finally {
                            c.resizingInterval = false
                            preview = null
                        }
                    }
                } finally {
                    if (preview?.invoke()?.source == interval) preview = null
                }
            }
            key(interval.id()) {
                Box(Modifier.offset(49.dp + dayWidth * day, (32 + start * 33f / 60).dp)
                    .size(dayWidth, span.coerceAtLeast(2f).dp).padding(horizontal = 2.dp)
                    .background(if (moving) Soft else Tint, shape).border(1.dp, if (enabled) Color(0xFF879D6C) else Line, shape)
                    .then(if (enabled) drag() else Modifier).clickable(enabled = enabled) { c.edit(intervalDraft(c.page, c.week, interval)) }) {
                    if (span >= 19f && dayWidth >= 91.dp) Text(interval.period(), Modifier.padding(horizontal = 5.dp), style = MaterialTheme.typography.labelSmall)
                    if (enabled && span > 28f) Box(Modifier.align(Alignment.Center).size(16.dp, 3.dp).background(Olive.copy(alpha = .5f), shape))
                }
                if (enabled) Handle.entries.forEach { handle ->
                    val upper = handle == Handle.Start
                    val radius = minOf(18.dp, dayWidth / 4)
                    val x = 49.dp + dayWidth * day + if (upper) dayWidth * .25f else dayWidth * .75f
                    val boundary = if (upper) start else start + duration
                    val active = moving && move?.handle == handle
                    val position = if (!moving) boundary else if (upper) move!!.start else move!!.end
                    Box(Modifier.offset(x - radius, (32 + boundary * 33f / 60).dp - 18.dp)
                        .size(radius * 2, 36.dp).then(drag(handle))
                        .semantics { contentDescription = if (upper) "Изменить начало интервала" else "Изменить конец интервала" },
                        contentAlignment = Alignment.Center) {
                        if (!moving || move?.handle != null) {
                            Box(Modifier.offset(y = ((position - boundary) * 33f / 60).dp)
                                .size(if (active) 14.dp else 11.dp).background(Olive, CircleShape)
                                .border(2.dp, Color.White, CircleShape))
                        }
                    }
                }
            }
        }
        move?.let { target ->
            val date = days[target.day]
            val error = target.problem(c, date, list)
            val color = if (error == null) Olive else Danger
            Box(Modifier.offset(49.dp + dayWidth * target.day, (32 + target.start * 33f / 60).dp)
                .size(dayWidth, ((target.end - target.start) * 33f / 60).coerceAtLeast(3f).dp)
                .padding(horizontal = 1.dp).background(color.copy(alpha = .25f), shape).border(2.dp, color, shape))
            val y = with(density) { target.finger.toDp() }
            val labelY = if (target.finger < topEdge + 3 * hourPx) y + 34.dp else y - 85.dp
            Column(Modifier.align(Alignment.TopCenter).offset(y = labelY).background(color, shape).padding(10.dp, 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${c.runtime.formatDate(date)} · ${clockTime(target.start)}–${clockTime(target.end)}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (error != null) Text(error, color = Color.White, fontSize = 12.sp)
            }
        }
    }
}
