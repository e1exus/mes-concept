package mes

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.window.Dialog

internal val LocalPageScroll = compositionLocalOf<ScrollState> { error("Нет прокрутки страницы") }

interface NativeFiles {
    fun pickDocument(callback: (Transfer?) -> Unit)
    fun saveDocument(file: Transfer, callback: (Boolean) -> Unit)
}

@Composable
fun MesApp(
    controller: Controller,
    files: NativeFiles,
    connect: (String, () -> Unit) -> Unit = { _, login -> login() },
    backHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> },
) {
    val user = controller.account
    if (user != null && controller.visible && !controller.busy && controller.form == null && controller.confirmation == null) LaunchedEffect(user, controller.page) {
        var ticks = 0
        while (true) {
            kotlinx.coroutines.delay(if (ticks == 0) 800L else 3500L)
            controller.sync(++ticks % 4 == 0)
        }
    }
    if (user != null) LaunchedEffect(user) {
        while (true) {
            controller.now = controller.runtime.now(controller.zone)
            kotlinx.coroutines.delay(5000)
        }
    }
    var menu by remember(user) { mutableStateOf(false) }
    var profile by remember(user) { mutableStateOf(false) }
    var compact by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val draft = controller.form
    val profileName = controller.displayName.ifBlank { user?.username.orEmpty() }

    fun closeDraft() {
        if (controller.busy) return
        if (draft?.changed == true || draft?.uncertain != null) discard = true else controller.closeForm()
    }
    backHandler(user != null && (controller.canBack || menu || profile || draft != null || controller.confirmation != null)) {
        when {
            controller.confirmation != null -> controller.ask(null)
            discard -> discard = false
            draft != null -> closeDraft()
            menu -> menu = false
            profile -> profile = false
            else -> controller.back()
        }
    }

    MaterialTheme(colorScheme = lightColorScheme(
        primary = Olive, onPrimary = Color.White, primaryContainer = Soft, onPrimaryContainer = Ink,
        secondary = Muted, secondaryContainer = Soft, onSecondaryContainer = Ink,
        background = Canvas, onBackground = Ink, surface = Paper, onSurface = Ink,
        surfaceContainer = Paper, surfaceContainerHigh = Paper, surfaceContainerHighest = Soft,
        surfaceVariant = Soft, onSurfaceVariant = Muted, outline = Color(0xFF777777), outlineVariant = Line,
        error = Color(0xFF812D26), errorContainer = Color(0xFFF7EDEB), onErrorContainer = Color(0xFF521F1A),
    )) {
        Surface(Modifier.fillMaxSize(), color = Canvas) {
            if (user == null) Login(controller, connect)
            else BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val wide = maxWidth > 800.dp
                val sections = buildList {
                    add(Screen.PLAN)
                    if (user.orders) add(Screen.ORDERS)
                    if (user.employee != null) add(Screen.AVAILABILITY)
                    if (user.planning || user.orders) add(Screen.EMPLOYEES)
                    add(Screen.NOTICES)
                    if (user.admin) add(Screen.ACCOUNTS)
                    if (user.orders) add(Screen.HISTORY)
                }
                val top = listOf(Screen.PLAN, Screen.ORDERS, Screen.AVAILABILITY, Screen.NOTICES).filter { it in sections }
                val extra = sections.filter { it !in top }
                val sectionIndex = top.indexOf(controller.section).let { if (it < 0) top.size else it }
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        if (wide) {
                            Column(
                                Modifier.width(if (compact) 72.dp else 220.dp).fillMaxHeight().background(Soft)
                                    .padding(horizontal = if (compact) 12.dp else if (this@BoxWithConstraints.maxWidth > 1100.dp) 17.dp else 9.dp, vertical = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (compact) Arrangement.Center else Arrangement.SpaceBetween) {
                                    if (!compact) Text("MES", Modifier.padding(start = 10.dp), fontWeight = FontWeight.ExtraBold, fontSize = 23.sp, color = Olive)
                                    IconControl(if (compact) "»" else "«", if (compact) "Развернуть меню" else "Свернуть меню") { compact = !compact }
                                }
                                Spacer(Modifier.height(12.dp))
                                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    sections.forEach { screen ->
                                        NavItem(screen, controller.section == screen, if (compact) "" else screen.title,
                                            Modifier.fillMaxWidth(), count = controller.unread) { controller.section(screen) }
                                    }
                                }
                                AccountButton(profileName, compact, if (compact) Modifier.size(48.dp) else Modifier.fillMaxWidth().raised(17), subtitle = when {
                                    user.admin -> "Администратор"
                                    user.orders || user.planning -> "Организатор"
                                    else -> "Сотрудник"
                                }) { profile = true }
                            }
                            VerticalDivider(color = Line)
                        }
                        val split = wide && (controller.page.screen == Screen.PLAN || controller.planDetail)
                        val screenKey = if (split) Page(Screen.PLAN) else controller.page
                        var previousIndex by remember { mutableIntStateOf(sectionIndex) }
                        val direction = sectionIndex.compareTo(previousIndex)
                        SideEffect { previousIndex = sectionIndex }
                        key(screenKey) {
                            val transition = remember { androidx.compose.animation.core.Animatable(0f) }
                            val slide = remember { if (!wide && !controller.canBack) direction else 0 }
                            LaunchedEffect(Unit) { transition.animateTo(1f, tween(if (slide == 0) 180 else 310)) }
                            val scroll = rememberScrollState()
                            var pull by remember { mutableFloatStateOf(0f) }
                            val gesture = Modifier.pointerInput(scroll) {
                                val threshold = 82.dp.toPx()
                                awaitEachGesture {
                                    val down = awaitFirstDown(false, PointerEventPass.Initial)
                                    val atTop = !scroll.canScrollBackward
                                    val atBottom = !scroll.canScrollForward
                                    if ((!atTop && !atBottom) || controller.busy) return@awaitEachGesture
                                    try {
                                        do {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.singleOrNull() ?: break
                                            if (controller.resizingInterval) break
                                            if (pull == 0f && change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                                            val delta = change.position - down.position
                                            if (pull == 0f && delta.getDistance() < viewConfiguration.touchSlop) continue
                                            if (kotlin.math.abs(delta.y) <= kotlin.math.abs(delta.x)) break
                                            if (delta.y < 0 && !atBottom || delta.y > 0 && !atTop) break
                                            pull = (delta.y / threshold).coerceIn(-1f, 1f)
                                            change.consume()
                                            if (!change.pressed && kotlin.math.abs(pull) >= 1f) controller.refreshCurrent()
                                        } while (event.changes.any { it.pressed })
                                    } finally { pull = 0f }
                                }
                            }
                            Box(Modifier.fillMaxSize().then(gesture)) {
                                Column(Modifier.fillMaxSize().verticalScroll(scroll)
                                    .padding(horizontal = if (!wide) 14.dp else if (this@BoxWithConstraints.maxWidth <= 1150.dp) 24.dp else 54.dp,
                                        vertical = if (wide) 44.dp else 18.dp)
                                    .graphicsLayer {
                                        alpha = transition.value
                                        translationX = slide * 32.dp.toPx() * (1 - transition.value)
                                        translationY = if (slide == 0) 6.dp.toPx() * (1 - transition.value) else 0f
                                    }) {
                                    if (split) PlanPage(controller, controller.state(Page(Screen.PLAN)), true)
                                    else CompositionLocalProvider(LocalPageScroll provides scroll) { PageView(controller, wide, false) }
                                }
                                if (pull != 0f) {
                                    val edge = if (pull < 0) Alignment.BottomCenter else Alignment.TopCenter
                                    Surface(Modifier.align(edge).padding(8.dp), color = Ink, shape = CircleShape) {
                                        Text(if (kotlin.math.abs(pull) >= 1f) "Отпустите для обновления" else "Потяните ещё",
                                            Modifier.padding(16.dp, 8.dp), color = Color.White, fontSize = 13.sp)
                                    }
                                }
                                val load = controller.state()
                                if (load.running && load.data != null) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                            }
                        }
                    }
                    controller.notice?.let { message ->
                        LaunchedEffect(message) { kotlinx.coroutines.delay(5000); controller.message(null) }
                        Surface(color = Ink, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconControl("×", "Закрыть сообщение") { controller.message(null) }
                            }
                        }
                    }
                    if (!wide) {
                        HorizontalDivider(color = Line)
                        Box(Modifier.fillMaxWidth().background(Paper).padding(4.dp)) {
                            val active = if (menu || profile) top.size else sectionIndex
                            SlidingHighlight(active, top.size + 1, Modifier.padding(horizontal = 1.dp).well())
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                top.forEach { item ->
                                    val label = when (item) {
                                        Screen.AVAILABILITY -> "График"
                                        Screen.NOTICES -> "Входящие"
                                        else -> item.title
                                    }
                                    NavItem(item, controller.section == item, label, Modifier.weight(1f), true, controller.unread) { controller.section(item) }
                                }
                                if (extra.isNotEmpty()) NavButton("menu", "Меню", "Ещё", controller.section in extra, Modifier.weight(1f), true) { menu = true }
                                else NavButton("employees", "Профиль", "Профиль", profile, Modifier.weight(1f), true) { profile = true }
                            }
                        }
                    }
                }
            }
        }

        if (menu && user != null) {
            DialogPanel("Меню", close = { menu = false }) {
                AccountButton(profileName, false, Modifier.fillMaxWidth().raised(17), subtitle = "Мой профиль") {
                    menu = false
                    profile = true
                }
                if (user.orders) {
                    SoftButton("Журнал", fill = true) { menu = false; controller.section(Screen.HISTORY) }
                }
                if (user.orders || user.planning) SoftButton("Сотрудники", fill = true) { menu = false; controller.section(Screen.EMPLOYEES) }
                if (user.admin) SoftButton("Аккаунты", fill = true) { menu = false; controller.section(Screen.ACCOUNTS) }
            }
        }
        if (profile && user != null) {
            DialogPanel("Профиль", close = { profile = false }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    Initials(profileName, null)
                    Column {
                        Text(profileName, style = MaterialTheme.typography.titleMedium)
                        Hint(if (user.admin) "Администратор" else if (user.orders || user.planning) "Организатор" else "Сотрудник")
                    }
                }
                var settings by remember { mutableStateOf(false) }
                SoftButton("Подключение", fill = true) { settings = !settings }
                if (settings) {
                    var server by remember { mutableStateOf(controller.server) }
                    Input("Адрес сервера", server, { server = it }, "Для следующего входа")
                    Hint("Время производства · ${controller.zone}")
                    SoftButton("Применить и выйти", fill = true, enabled = !controller.busy &&
                        controller.runtime.validServer(server.trim())) {
                        controller.server = server.trim()
                        profile = false
                        controller.logout()
                    }
                }
                SoftButton("Выйти", primary = true, enabled = !controller.busy, fill = true) { profile = false; controller.logout() }
            }
        }
        if (user != null && draft != null) {
            EditDialog(controller, draft, files, obscured = controller.confirmation != null || discard, close = ::closeDraft)
        }
        if (user != null) controller.confirmation?.let { command ->
            DialogPanel(draft?.title ?: "Подтвердите действие", { controller.ask(null) }) {
                Text(command.confirm.orEmpty())
                SoftButton("Подтвердить", primary = true, fill = true) { controller.execute(command) }
                SoftButton("Вернуться", fill = true) { controller.ask(null) }
            }
        }
        if (discard) {
            DialogPanel("Выйти из формы?", { discard = false }) {
                Text("Несохранённый ввод будет потерян.")
                SoftButton("Остаться", primary = true, fill = true) { discard = false }
                SoftButton("Выйти", fill = true) { controller.closeForm(); discard = false }
            }
        }
        val download = controller.pendingFile
        LaunchedEffect(download) {
            if (download != null) files.saveDocument(download) { ok ->
                controller.message(if (ok) "Документ сохранён." else "Документ не сохранён.")
                controller.fileHandled()
            }
        }
    }
}

@Composable
private fun Login(c: Controller, connect: (String, () -> Unit) -> Unit) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Title("Вход в MES")
            CardPanel {
                Input("Логин", username, { username = it }, "", enabled = !c.signingIn)
                Input("Пароль", password, { password = it }, "", kind = "password", enabled = !c.signingIn)
                (c.loginMessage ?: c.notice)?.let { Callout(it, true) }
                SoftButton(if (c.signingIn) "Входим…" else "Войти", primary = true, fill = true, enabled = !c.signingIn) { connect(c.server) { c.login(username, password) } }
                if (c.loginMessage != null && !c.signingIn && c.server != c.runtime.defaultServer) {
                    SoftButton("Вернуться к основному серверу", fill = true) {
                        c.resetServer()
                        password = ""
                    }
                }

            }
        }
    }
}

@Composable
internal fun Title(text: String, leading: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        leading?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            NavigationIcon("plan", 16, Olive)
            Text(it, color = Olive, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        } }
        BoxWithConstraints {
            val size = if (maxWidth < 500.dp) 30.sp else if (maxWidth < 800.dp) 37.sp else 46.sp
            Text(text, fontSize = size, lineHeight = size * 1.1f, letterSpacing = (-.045).em, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@Composable
internal fun Hint(text: String) = Text(text, color = Muted, style = MaterialTheme.typography.bodySmall)

@Composable
internal fun CardPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().raised(22, large = true).padding(18.dp), verticalArrangement = Arrangement.spacedBy(Gap), content = content)
}

@Composable
internal fun RowCard(title: String, detail: String? = null, label: String? = null, onClick: (() -> Unit)? = null) {
    val modifier = Modifier.fillMaxWidth().raised(16)
    Row(if (onClick == null) modifier.padding(13.dp) else modifier.clickable(role = Role.Button, onClick = onClick).padding(13.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Heading(title)
            if (!detail.isNullOrBlank()) Hint(detail)
        }
        if (!label.isNullOrBlank()) Box(Modifier.widthIn(max = 132.dp)) { BadgeText(label) }
        if (onClick != null) NavigationIcon("›", 14, Muted)
    }
}

@Composable
internal fun BadgeText(label: String) {
    val (bg, fg) = when {
        label.startsWith("Отмен") || label == "Отключён" -> Color(0xFFF6E1DE) to Danger
        label.startsWith("Ожидает") || label.startsWith("Нужен") -> Color(0xFFF7E9CA) to Color(0xFF764909)
        label.startsWith("Заверш") || label in listOf("Активен", "Согласована", "В работе", "Поработали") -> Tint to Color(0xFF40542C)
        else -> Soft to Muted
    }
    Text(label, Modifier.background(bg, RoundedCornerShape(8.dp)).padding(8.dp, 5.dp),
        color = fg, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
}

@Composable
internal fun SoftButton(text: String, primary: Boolean = false, fill: Boolean = false, enabled: Boolean = true, subtle: Boolean = false, action: () -> Unit) {
    val destructive = text.startsWith("Отменить") || text.startsWith("Удалить") || text == "Отказаться"
    val background = if (text == "Выйти") Color(0xFFB34347) else if (primary) { if (destructive) Danger else Olive } else Paper
    val modifier = if (fill) Modifier.fillMaxWidth() else Modifier
    Row(modifier.heightIn(min = 45.dp).then(if (subtle) Modifier.well() else Modifier.raised(12, background)).clickable(enabled, role = Role.Button, onClick = action)
        .padding(13.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        val color = when { primary -> Color.White; destructive -> Danger; subtle -> Muted; else -> Ink }.copy(alpha = if (enabled) 1f else .5f)
        val icon = when {
            text.startsWith("Добавить") || text.startsWith("Новый") || text == "Создать аккаунт" -> "+"
            text.startsWith("Изменить") -> "edit"
            text == "Назад" -> "‹"
            text == "История" -> "history"
            text == "Сегодня" -> "plan"
            else -> null
        }
        if (icon != null) NavigationIcon(icon, 17, color)
        Text(text, color = color, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun IconControl(symbol: String, name: String, enabled: Boolean = true, action: () -> Unit) {
    Box(Modifier.size(44.dp).raised().clickable(enabled, role = Role.Button, onClick = action)
        .semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
        NavigationIcon(symbol, if (symbol == "‹" || symbol == "›") 15 else 18, if (enabled) Ink else Muted)
    }
}

@Composable
internal fun Callout(text: String, error: Boolean = false) {
    Surface(color = if (error) MaterialTheme.colorScheme.errorContainer else Soft, shape = RoundedCornerShape(12.dp)) {
        Text(text, Modifier.fillMaxWidth().padding(11.dp), color = if (error) MaterialTheme.colorScheme.onErrorContainer else Ink)
    }
}

@Composable
internal fun DialogPanel(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close) {
        Surface(Modifier.widthIn(max = 530.dp).fillMaxWidth(), shape = Shape, color = Paper) {
            Column(Modifier.heightIn(max = 730.dp).verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(Gap)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    IconControl("×", "Закрыть", action = close)
                }
                content()
            }
        }
    }
}

@Composable
internal fun Input(caption: String, text: String, change: (String) -> Unit, hint: String,
                   error: String? = null, kind: String = "text", enabled: Boolean = true) {
    val multiline = kind == "multi"
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(caption, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        if (hint.isNotBlank()) Hint(hint)
        BasicTextField(text, { value ->
            if (kind == "time" && value.length == 3 && value.all(Char::isDigit) && text.length == 2) {
                change(value.take(2) + ":" + value.last())
            } else if (kind != "time" || value.length <= 5) change(value)
        }, Modifier.fillMaxWidth().heightIn(min = if (multiline) 82.dp else 44.dp)
            .well().then(if (error == null) Modifier else Modifier.border(1.dp, Danger, RoundedCornerShape(13.dp)))
            .padding(12.dp), enabled = enabled, readOnly = kind == "fixed",
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink), cursorBrush = SolidColor(Olive),
            singleLine = !multiline, keyboardOptions = KeyboardOptions(keyboardType = when (kind) {
                "time" -> KeyboardType.Phone
                "number" -> KeyboardType.Number
                "password" -> KeyboardType.Password
                else -> KeyboardType.Text
            }),
            visualTransformation = if (kind == "password") PasswordVisualTransformation() else VisualTransformation.None)
        if (error != null) Text(error, color = Danger, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AccountButton(name: String, compact: Boolean, modifier: Modifier, subtitle: String = "", action: () -> Unit) {
    Row(modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).clickable(
        onClickLabel = "Открыть профиль", role = Role.Button, onClick = action,
    ).semantics { contentDescription = "Профиль $name" }.padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = if (compact) Arrangement.Center else Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Initials(name, null)
        if (!compact) Column(Modifier.weight(1f)) {
            Text(name, maxLines = 1, lineHeight = 18.sp, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1)
        }
    }
}

@Composable
private fun NavItem(screen: Screen, selected: Boolean, label: String, modifier: Modifier, mobile: Boolean = false, count: Int = 0, action: () -> Unit) =
    NavButton(screen.name.lowercase(), screen.title, label, selected, modifier, mobile, if (screen == Screen.NOTICES) count else 0, action)

@Composable
private fun NavButton(symbol: String, name: String, label: String, selected: Boolean, modifier: Modifier, mobile: Boolean, count: Int = 0, action: () -> Unit) {
    val style = modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
        .then(if (selected && !mobile) Modifier.well(Tint) else Modifier)
        .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = action)
        .semantics { contentDescription = name }
        .padding(start = if (mobile || label.isBlank()) 4.dp else 12.dp, end = 4.dp, top = 3.dp, bottom = 3.dp)
    if (mobile) Column(style.heightIn(min = 50.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            NavigationIcon(symbol)
            if (count > 0) Text(if (count > 9) "9+" else count.toString(), Modifier.offset(x = 14.dp, y = (-3).dp).background(Olive, CircleShape).padding(horizontal = 4.dp), color = Color.White, fontSize = 10.sp, lineHeight = 14.sp)
        }
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else Row(style, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (label.isBlank()) Arrangement.Center else Arrangement.spacedBy(9.dp)) {
        NavigationIcon(symbol)
        if (label.isNotBlank()) Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, color = if (selected) Olive else Muted, fontWeight = FontWeight.SemiBold)
        if (count > 0 && label.isNotBlank()) Text(if (count > 99) "99+" else count.toString(), Modifier.background(Olive, CircleShape).padding(6.dp, 1.dp), fontSize = 11.sp, color = Color.White)
    }
}
