package mes

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonElement

enum class Screen(val title: String) {
    PLAN("План"), ORDERS("Заказы"), AVAILABILITY("Доступность"), NOTICES("Уведомления"),
    EMPLOYEES("Сотрудники"), ACCOUNTS("Аккаунты"), HISTORY("Журнал"),
    ORDER("Заказ"), WORK("Работа"), SESSION("Сессия"), EMPLOYEE("Сотрудник"), NOTES("Заметки")
}

data class Page(val screen: Screen, val key: Long = 0, val context: String = "") {
    val path get() = when (screen) {
        Screen.ORDER -> "/api/orders/$key"
        Screen.WORK -> "/api/works/$key"
        Screen.SESSION -> "/api/executions/$key"
        Screen.NOTES, Screen.HISTORY -> context
        else -> ""
    }
}

data class Content(
    val item: Record = fields(),
    val list: List<Record> = emptyList(),
    val employees: List<Record> = emptyList(),
    val works: Map<Long, Record> = emptyMap(),
    val stages: List<Record> = emptyList(),
    val report: Record? = null,
    val comments: List<Record> = emptyList(),
)

data class Load(val data: Content? = null, val running: Boolean = false, val error: String? = null)

class Controller(val runtime: Runtime, private val scope: CoroutineScope) {
    var server by mutableStateOf(runtime.preference("server") ?: runtime.defaultServer)
    var zone by mutableStateOf(runtime.preference("zone") ?: "UTC")
    var account by mutableStateOf<Account?>(null)
        private set
    var displayName by mutableStateOf("")
        private set
    var signingIn by mutableStateOf(false)
        private set
    var loginMessage by mutableStateOf<String?>(null)
        private set
    private var api: Api? = null
    private var identity: Pair<String, Long>? = null
    private var stack by mutableStateOf(listOf(Page(Screen.PLAN)))
    val page get() = stack.last()
    val section get() = stack.first().screen
    val planDetail get() = page.screen == Screen.SESSION && stack.getOrNull(stack.lastIndex - 1)?.screen == Screen.PLAN
    val canBack get() = stack.size > 1

    var day by mutableStateOf(runtime.now(zone).take(10))
        private set
    var mine by mutableStateOf(false)
        private set
    var employeeFilter by mutableStateOf<Long?>(null)
        private set
    var archived by mutableStateOf(false)
        private set
    var extended by mutableStateOf(false)
        private set
    var week by mutableStateOf(day)
        private set
    var conflicts by mutableStateOf<List<Record>>(emptyList())
        private set
    var form by mutableStateOf<Draft?>(null)
        private set
    var confirmation by mutableStateOf<Command?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var pendingFile by mutableStateOf<Transfer?>(null)
        private set
    private val loads = mutableStateMapOf<Page, Load>()
    private var reading: Job? = null
    private var looking: Job? = null

    fun state(key: Page = page) = loads[key] ?: Load(running = true)
    fun message(text: String?) { notice = text }

    fun login(username: String, password: String) {
        if (signingIn) return
        val base = server.trim().trimEnd('/')
        if (!runtime.validServer(base) || !runtime.validZone(zone.trim())) {
            loginMessage = "Укажите адрес сервера и часовую зону, например UTC."
            return
        }
        if (username.isBlank() || password.isBlank()) {
            loginMessage = "Введите логин и пароль."
            return
        }
        signingIn = true
        notice = null
        loginMessage = null
        scope.launch {
            try {
                val value = Api(base, runtime.transport).json("/api/session/login", "POST", fields("username" to username.trim(), "password" to password))
                val session = Api(base, runtime.transport, value.record().text("accessToken"))
                val user = Account(session.get("/api/session"))
                val next = base to user.id
                if (identity != next || !permitted(section, user)) {
                    form = null
                    confirmation = null
                    stack = listOf(Page(if (user.admin) Screen.ORDERS else Screen.PLAN))
                    mine = user.employee != null && !user.planning && !user.orders
                    employeeFilter = null
                    archived = false
                    day = runtime.now(zone.trim()).take(10)
                    week = day
                    conflicts = emptyList()
                }
                zone = zone.trim()
                runtime.preference("server", base)
                runtime.preference("zone", zone)
                api = session
                identity = next
                account = user
                displayName = user.username
                user.employee?.let { id ->
                    scope.launch {
                        try {
                            val name = session.get("/api/employees/$id").text("name")
                            if (api === session && name.isNotBlank()) displayName = name
                        } catch (_: ApiError) {
                            // Staff may be unavailable while authentication and the production API work.
                        }
                    }
                }
                refresh()
            } catch (e: ApiError) {
                loginMessage = if (e.status == 401) "Проверьте логин и пароль." else e.message
            } finally {
                signingIn = false
            }
        }
    }

    private fun expire() {
        reading?.cancel()
        looking?.cancel()
        api = null
        account = null
        loads.clear()
        confirmation = null
        pendingFile = null
        loginMessage = "Сессия истекла. Войдите снова."
    }

    fun logout() {
        if (busy) return
        val session = api ?: return
        busy = true
        scope.launch {
            try {
                session.json("/api/session/logout", "POST")
                loginMessage = null
            } catch (e: ApiError) {
                loginMessage = if (e.status == 401) null else "Вы вышли на устройстве. Сервер не подтвердил отзыв сессии."
            } finally {
                reading?.cancel()
                looking?.cancel()
                api = null
                identity = null
                account = null
                form = null
                confirmation = null
                pendingFile = null
                notice = null
                loads.clear()
                busy = false
            }
        }
    }

    private fun permitted(screen: Screen, user: Account) = when (screen) {
        Screen.ORDERS, Screen.HISTORY -> user.orders
        Screen.EMPLOYEES -> user.orders || user.planning
        Screen.ACCOUNTS -> user.admin
        Screen.AVAILABILITY -> user.employee != null
        else -> true
    }

    fun section(screen: Screen) {
        if (busy) return
        val user = account ?: return
        if (!permitted(screen, user)) return
        stack = listOf(Page(screen, if (screen == Screen.AVAILABILITY) user.employee ?: return else 0))
        extended = false
        if (screen == Screen.AVAILABILITY) conflicts = emptyList()
        notice = null
        refresh()
    }

    fun open(target: Page) {
        if (busy) return
        stack = if (planDetail && target.screen == Screen.SESSION) stack.dropLast(1) + target else stack + target
        if (target.screen == Screen.HISTORY) extended = false
        notice = null
        refresh()
    }

    fun back() {
        if (!canBack || busy) return
        stack = stack.dropLast(1)
        notice = null
        refresh()
    }

    fun selectDay(date: String) { day = date; resetPlan() }
    fun selectMine(value: Boolean) { mine = value; resetPlan() }
    fun selectEmployee(value: Long?) { employeeFilter = value; resetPlan() }
    private fun resetPlan() {
        if (planDetail) stack = stack.dropLast(1)
        refresh()
    }
    fun selectArchive(value: Boolean) { archived = value; refresh() }
    fun selectExtended(value: Boolean) { extended = value; refresh() }
    fun selectWeek(value: String) { week = value }

    fun refresh(target: Page = page) {
        val session = api ?: return
        val user = account ?: return
        reading?.cancel()
        val previous = state(target).data
        loads[target] = Load(previous, running = true)
        reading = scope.launch {
            try {
                loads[target] = Load(load(session, user, target))
            } catch (e: ApiError) {
                if (e.status == 401) expire()
                else loads[target] = Load(if (e.status == 403 || e.status == 404) null else previous, error = e.message)
            }
        }
    }

    private suspend fun people(api: Api): List<Record> = try {
        api.list("/api/employees")
    } catch (e: ApiError) {
        if (!e.uncertain) throw e
        emptyList()
    }

    private suspend fun load(api: Api, user: Account, page: Page): Content = when (page.screen) {
        Screen.PLAN -> coroutineScope {
            val employee = if (mine) user.employee else employeeFilter
            val names = async { people(api) }
            val items = api.list("/api/plan?date=$day" + (employee?.let { "&employeeId=$it" } ?: ""))
            val gate = Semaphore(5)
            val work = items.mapNotNull { it.execution().id("workId") }.distinct().map { id ->
                async { id to gate.withPermit { api.optional("/api/works/$id") } }
            }.awaitAll().mapNotNull { (id, value) -> value?.let { id to it } }.toMap()
            Content(list = items, employees = names.await(), works = work)
        }
        Screen.ORDERS -> Content(list = api.list("/api/orders?archived=$archived"))
        Screen.ORDER -> coroutineScope {
            val item = api.get(page.path)
            val items = async { api.list("${page.path}/works") }
            val stages = async { if (item.closed()) emptyList() else api.list("${page.path}/stages") }
            Content(item, items.await(), stages = stages.await())
        }
        Screen.WORK -> coroutineScope {
            val item = async { api.get(page.path) }
            val list = async { api.list("${page.path}/executions") }
            val names = async { people(api) }
            val work = item.await()
            val stages = if (user.orders && !work.closed()) api.list("/api/orders/${work.id("orderId")}/stages") else emptyList()
            Content(work, list.await(), names.await(), stages = stages)
        }
        Screen.SESSION -> coroutineScope {
            val session = api.get(page.path)
            val names = async { people(api) }
            val report = async { api.optional("${page.path}/result") }
            val work = api.get("/api/works/${session.execution().id("workId")}")
            val result = report.await()
            val comments = if (result != null) api.list("${page.path}/result/comments") else emptyList()
            Content(session, employees = names.await(), works = mapOf(requireNotNull(work.id()) to work), report = result, comments = comments)
        }
        Screen.AVAILABILITY, Screen.EMPLOYEE -> coroutineScope {
            val record = async { api.get("/api/employees/${page.key}") }
            val intervals = async { api.list("/api/employees/${page.key}/availability") }
            Content(record.await(), intervals.await())
        }
        Screen.EMPLOYEES -> Content(list = api.list("/api/employees"))
        Screen.ACCOUNTS -> Content(list = api.list("/api/accounts"), employees = people(api))
        Screen.NOTICES -> Content(list = api.list("/api/notifications"))
        Screen.HISTORY -> Content(list = api.list((page.context.ifBlank { "/api/history" }) + "?extended=${user.admin && extended}"))
        Screen.NOTES -> Content(list = api.list(page.path))
    }

    fun edit(draft: Draft) {
        if (!busy) { notice = null; form = draft }
    }
    fun closeForm() {
        if (busy) return
        looking?.cancel()
        form = null
    }
    fun ask(command: Command?) { if (!busy) confirmation = command }

    fun candidates(draft: Draft) {
        val session = api ?: return
        if (draft.finding || !draft.checkTime(runtime)) return
        val stamp = draft.candidateKey()
        draft.finding = true
        draft.error = null
        draft.candidates = null
        looking?.cancel()
        looking = scope.launch {
            try {
                val items = session.list("/api/plan/employees?date=${draft["date"]}&startTime=${draft["startTime"]}&endTime=${draft["endTime"]}")
                if (stamp == draft.candidateKey()) draft.candidates = items
            } catch (e: ApiError) {
                if (e.status == 401) expire() else draft.error = e.message
            } finally {
                draft.finding = false
            }
        }
    }

    fun submit(draft: Draft) {
        if (busy || draft.uncertain != null) return
        val cmd = draft.command(runtime) ?: return
        if (cmd.confirm != null) ask(cmd) else execute(cmd)
    }

    fun execute(command: Command) {
        val session = api ?: return
        if (busy) return
        val draft = form
        busy = true
        confirmation = null
        notice = null
        if (draft != null) draft.error = null
        scope.launch {
            var next: Page? = null
            try {
                val result = session.json(command.path, command.method, command.data)
                if (command.availability) conflicts = result.records().ifEmpty { result.record().rows("conflicts") }
                next = command.next?.invoke(result)
                if (command.archives) archived = true
                form = null
                notice = command.success
            } catch (e: ApiError) {
                if (e.status == 401) expire()
                else if (e.uncertain || e.status == 409) {
                    val recovery = draft ?: Draft.recovery(command, page).also { form = it }
                    recovery.uncertain = command
                    recovery.error = e.message
                    recovery.retryAfterCheck = e.status == 409
                } else if (draft != null) draft.error = e.message
                else notice = e.message
            } finally {
                busy = false
            }
            if (account != null) {
                if (next != null) open(next) else if (form == null) refresh()
            }
        }
    }

    fun verify(draft: Draft) {
        val session = api ?: return
        val command = draft.uncertain ?: return
        if (busy) return
        busy = true
        draft.error = null
        scope.launch {
            var next: Page? = null
            try {
                val path = command.verifyPath
                val result = try { session.json(path) } catch (e: ApiError) {
                    if (e.status == 404) null else throw e
                }
                if (command.verified?.invoke(result) == true) {
                    notice = "Состояние подтверждено сервером."
                    next = result?.let { command.next?.invoke(it) }
                    form = null
                } else {
                    draft.checkResult = if (result is kotlinx.serialization.json.JsonArray) {
                        "Сервер вернул записей: ${result.records().size}. Проверьте обновлённый список перед новой отправкой."
                    } else "Сохранение не подтверждено. Проверьте состояние на экране перед повтором."
                    if (draft.retryAfterCheck) draft.uncertain = null
                }
            } catch (e: ApiError) {
                if (e.status == 401) expire() else draft.error = e.message
            } finally {
                busy = false
            }
            if (account != null) { if (next != null) open(next) else refresh() }
        }
    }

    fun download(path: String, name: String) {
        val session = api ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                pendingFile = session.file(path, name)
            } catch (e: ApiError) {
                if (e.status == 401) expire() else notice = e.message
            } finally {
                busy = false
            }
        }
    }
    fun fileHandled() { pendingFile = null }
}
