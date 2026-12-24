package mes

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

interface NativeFiles {
    fun pickDocument(callback: (Transfer?) -> Unit)
    fun saveDocument(file: Transfer, callback: (Boolean) -> Unit)
    fun avatar(key: String): ImageBitmap?
    fun changeAvatar(key: String, callback: () -> Unit)
    fun removeAvatar(key: String)
}

internal val Paper = Color.White
internal val Canvas = Color(0xFFF9F9F9)
internal val Soft = Color(0xFFF0F0F0)
internal val Line = Color(0xFFDDDDDD)
internal val Ink = Color(0xFF212121)
internal val Muted = Color(0xFF5A5A5A)
internal val Shape = RoundedCornerShape(18.dp)
internal val Gap = 12.dp

@Composable
fun MesApp(
    controller: Controller,
    files: NativeFiles,
    connect: (String, () -> Unit) -> Unit = { _, login -> login() },
    backHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> },
) {
    val user = controller.account
    var menu by remember(user) { mutableStateOf(false) }
    var profile by remember(user) { mutableStateOf(false) }
    var compact by remember { mutableStateOf(false) }
    var avatarRevision by remember { mutableIntStateOf(0) }
    var discard by remember { mutableStateOf(false) }
    val draft = controller.form
    val avatarKey = user?.let { "${controller.server.trimEnd('/')}|${it.id}" }.orEmpty()
    val profileName = controller.displayName.ifBlank { user?.username.orEmpty() }
    val avatar = remember(avatarKey, avatarRevision) { if (user == null) null else files.avatar(avatarKey) }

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
        primary = Ink, onPrimary = Paper, primaryContainer = Soft, onPrimaryContainer = Ink,
        secondary = Muted, secondaryContainer = Soft, onSecondaryContainer = Ink,
        background = Canvas, onBackground = Ink, surface = Paper, onSurface = Ink,
        surfaceVariant = Soft, onSurfaceVariant = Muted, outline = Color(0xFF777777), outlineVariant = Line,
        error = Color(0xFF812D26), errorContainer = Color(0xFFF7EDEB), onErrorContainer = Color(0xFF521F1A),
    )) {
        Surface(Modifier.fillMaxSize(), color = Canvas) {
            if (user == null) Login(controller, connect)
            else BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val wide = maxWidth >= 820.dp
                val sections = buildList {
                    add(Screen.PLAN)
                    if (user.orders) add(Screen.ORDERS)
                    if (user.employee != null) add(Screen.AVAILABILITY)
                    if (user.planning || user.orders) add(Screen.EMPLOYEES)
                    add(Screen.NOTICES)
                    if (user.admin) add(Screen.ACCOUNTS)
                    if (user.orders) add(Screen.HISTORY)
                }
                val top = listOf(Screen.PLAN, Screen.AVAILABILITY, Screen.NOTICES).filter { it in sections }
                val extra = sections.filter { it !in top }
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        if (wide) {
                            Column(
                                Modifier.width(if (compact) 72.dp else 214.dp).fillMaxHeight().background(Soft)
                                    .padding(horizontal = 10.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                IconControl(if (compact) "»" else "«", if (compact) "Развернуть меню" else "Свернуть меню") { compact = !compact }
                                Spacer(Modifier.height(8.dp))
                                sections.forEach { screen ->
                                    NavItem(screen, controller.section == screen, if (compact) "" else screen.title,
                                        Modifier.fillMaxWidth()) { controller.section(screen) }
                                }
                                Spacer(Modifier.weight(1f))
                                AccountButton(profileName, avatar, compact, Modifier.fillMaxWidth()) { profile = true }
                            }
                            VerticalDivider(color = Line)
                        }
                        if (wide && controller.planDetail) {
                            Column(Modifier.weight(1.37f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp)) {
                                PlanPage(controller, controller.state(Page(Screen.PLAN)), current = controller.page.key)
                            }
                            VerticalDivider(color = Line)
                            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp)) {
                                PageView(controller, wide = true, embedded = true)
                            }
                        } else {
                            key(controller.page) {
                                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                    .padding(horizontal = if (wide) 34.dp else 16.dp, vertical = if (wide) 28.dp else 16.dp)) {
                                    PageView(controller, wide, false)
                                }
                            }
                        }
                    }
                    controller.notice?.let { message ->
                        Surface(color = Soft, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconControl("×", "Закрыть сообщение") { controller.message(null) }
                            }
                        }
                    }
                    if (!wide) {
                        HorizontalDivider(color = Line)
                        Row(
                            Modifier.fillMaxWidth().background(Paper).padding(horizontal = 4.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            top.forEach { item -> NavItem(item, controller.section == item, item.title, Modifier.weight(1f), true) { controller.section(item) } }
                            if (extra.isNotEmpty()) NavButton("menu", "Меню", "Меню", controller.section in extra, Modifier.weight(.86f), true) { menu = true }
                            AccountButton(profileName, avatar, false, Modifier.width(54.dp), mobile = true) { profile = true }
                        }
                    }
                }
            }
        }

        if (menu && user != null) {
            DialogPanel("Меню", close = { menu = false }) {
                if (user.orders) {
                    SoftButton("Заказы", fill = true) { menu = false; controller.section(Screen.ORDERS) }
                    SoftButton("Журнал", fill = true) { menu = false; controller.section(Screen.HISTORY) }
                }
                if (user.orders || user.planning) SoftButton("Сотрудники", fill = true) { menu = false; controller.section(Screen.EMPLOYEES) }
                if (user.admin) SoftButton("Аккаунты", fill = true) { menu = false; controller.section(Screen.ACCOUNTS) }
            }
        }
        if (profile && user != null) {
            DialogPanel("Профиль", close = { profile = false }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    Avatar(profileName, avatar)
                    Column {
                        Text(profileName, style = MaterialTheme.typography.titleMedium)
                        Hint(if (user.admin) "Администратор" else if (user.orders || user.planning) "Организатор" else "Сотрудник")
                    }
                }
                SoftButton("Выбрать аватар", fill = true) { files.changeAvatar(avatarKey) { avatarRevision++ } }
                if (avatar != null) SoftButton("Убрать аватар", fill = true) { files.removeAvatar(avatarKey); avatarRevision++ }
                SoftButton("Выйти", enabled = !controller.busy, fill = true) { profile = false; controller.logout() }
            }
        }
        if (user != null && draft != null) {
            EditDialog(controller, draft, files, obscured = controller.confirmation != null || discard, close = ::closeDraft)
        }
        if (user != null) controller.confirmation?.let { command ->
            AlertDialog(onDismissRequest = { controller.ask(null) }, title = { Text("Подтвердите действие") },
                text = { Text(command.confirm.orEmpty()) },
                confirmButton = { Button(onClick = { controller.execute(command) }) { Text("Подтвердить") } },
                dismissButton = { TextButton(onClick = { controller.ask(null) }) { Text("Вернуться") } })
        }
        if (discard) {
            AlertDialog(onDismissRequest = { discard = false }, title = { Text("Выйти из формы?") },
                text = { Text("Несохранённый ввод будет потерян.") },
                confirmButton = { Button(onClick = { controller.closeForm(); discard = false }) { Text("Выйти") } },
                dismissButton = { TextButton(onClick = { discard = false }) { Text("Остаться") } })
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
    var settings by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Title("Вход в рабочее пространство")
            CardPanel {
                Input("Логин", username, { username = it }, "Имя, выданное администратором.", enabled = !c.signingIn)
                Input("Пароль", password, { password = it }, "Пароль учётной записи.", kind = "password", enabled = !c.signingIn)
                (c.loginMessage ?: c.notice)?.let { Callout(it, true) }
                SoftButton(if (c.signingIn) "Входим…" else "Войти", primary = true, fill = true, enabled = !c.signingIn) { connect(c.server) { c.login(username, password) } }
                TextButton(onClick = { settings = !settings }, enabled = !c.signingIn) { Text("Подключение") }
                if (settings) {
                    Input("Адрес сервера", c.server, { c.server = it }, "Например, https://mes.example.org.")
                    Input("Часовая зона производства", c.zone, { c.zone = it }, "Название IANA, например UTC или Europe/Moscow.")
                } else Hint(c.server)
            }
        }
    }
}

@Composable
internal fun Title(text: String, leading: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        leading?.let { Hint(it) }
        Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@Composable
internal fun Hint(text: String) = Text(text, color = Muted, style = MaterialTheme.typography.bodySmall)

@Composable
internal fun CardPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), color = Paper, shape = Shape, border = androidx.compose.foundation.BorderStroke(1.dp, Line), shadowElevation = 2.dp) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(Gap), content = content)
    }
}

@Composable
internal fun RowCard(title: String, detail: String? = null, label: String? = null, onClick: (() -> Unit)? = null) {
    val modifier = Modifier.fillMaxWidth().clip(Shape).background(Paper).border(1.dp, Line, Shape)
    Row(if (onClick == null) modifier.padding(13.dp) else modifier.clickable(role = Role.Button, onClick = onClick).padding(13.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Heading(title)
            if (!detail.isNullOrBlank()) Hint(detail)
        }
        if (!label.isNullOrBlank()) BadgeText(label)
        if (onClick != null) Text("›", color = Muted)
    }
}

@Composable
internal fun BadgeText(label: String) {
    Surface(color = Soft, shape = RoundedCornerShape(8.dp)) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = Ink, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun SoftButton(text: String, primary: Boolean = false, fill: Boolean = false, enabled: Boolean = true, action: () -> Unit) {
    val modifier = (if (fill) Modifier.fillMaxWidth() else Modifier).heightIn(min = 46.dp)
    if (primary) Button(onClick = action, enabled = enabled, modifier = modifier, shape = RoundedCornerShape(13.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Soft, contentColor = Ink),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFAAAAAA))) { Text(text, fontWeight = FontWeight.SemiBold) }
    else OutlinedButton(onClick = action, enabled = enabled, modifier = modifier, shape = RoundedCornerShape(13.dp)) { Text(text) }
}

@Composable
internal fun IconControl(symbol: String, name: String, enabled: Boolean = true, action: () -> Unit) {
    IconButton(onClick = action, enabled = enabled, modifier = Modifier.semantics { contentDescription = name }) { Text(symbol) }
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
    OutlinedTextField(text, change, Modifier.fillMaxWidth(), enabled = enabled, readOnly = kind == "fixed",
        label = { Text(caption) }, supportingText = { Text(error ?: hint) }, isError = error != null,
        singleLine = !multiline, minLines = if (multiline) 3 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = when (kind) {
            "number" -> KeyboardType.Number
            "password" -> KeyboardType.Password
            else -> KeyboardType.Text
        }),
        visualTransformation = if (kind == "password") PasswordVisualTransformation() else VisualTransformation.None)
}

@Composable
private fun Avatar(username: String, bitmap: ImageBitmap?) {
    Box(Modifier.size(30.dp).clip(CircleShape).background(Line), contentAlignment = Alignment.Center) {
        if (bitmap == null) Text(username.take(1).uppercase(), fontWeight = FontWeight.SemiBold)
        else Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun AccountButton(name: String, bitmap: ImageBitmap?, compact: Boolean, modifier: Modifier, mobile: Boolean = false, action: () -> Unit) {
    Row(modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).clickable(
        onClickLabel = "Открыть профиль", role = Role.Button, onClick = action,
    ).semantics { contentDescription = "Профиль $name" }.padding(horizontal = 5.dp),
        horizontalArrangement = if (mobile || compact) Arrangement.Center else Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, bitmap)
        if (!compact) Text("⌄", color = Muted)
        if (!compact && !mobile) Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NavItem(screen: Screen, selected: Boolean, label: String, modifier: Modifier, mobile: Boolean = false, action: () -> Unit) =
    NavButton(screen.name.lowercase(), screen.title, label, selected, modifier, mobile, action)

@Composable
private fun NavButton(symbol: String, name: String, label: String, selected: Boolean, modifier: Modifier, mobile: Boolean, action: () -> Unit) {
    val style = modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
        .background(if (selected) Line else Color.Transparent)
        .clickable(role = Role.Button, onClick = action).semantics { contentDescription = name }.padding(horizontal = 4.dp, vertical = 3.dp)
    if (mobile) Column(style, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        NavigationIcon(symbol)
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else Row(style, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (label.isBlank()) Arrangement.Center else Arrangement.spacedBy(9.dp)) {
        NavigationIcon(symbol)
        if (label.isNotBlank()) Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
