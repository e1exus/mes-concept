package mes

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun DateModal(c: Controller, initial: String, futureOnly: Boolean = false, onClose: () -> Unit, onPick: (String) -> Unit) {
    val runtime = c.runtime
    val today = runtime.now(c.zone).take(10)
    var month by remember(initial) { mutableStateOf((if (futureOnly) maxOf(today, initial) else initial).take(7) + "-01") }
    val start = runtime.monday(month)
    val names = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
        "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")
    DialogPanel("Выберите дату", onClose) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconControl("‹", "Предыдущий месяц", !futureOnly || month.take(7) > today.take(7)) { month = runtime.dateOffset(month, -1).take(7) + "-01" }
            Heading("${names[month.substring(5, 7).toInt() - 1]} ${month.take(4)}")
            IconControl("›", "Следующий месяц") { month = runtime.dateOffset(month, 31).take(7) + "-01" }
        }
        Row {
            listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Hint(it) }
            }
        }
        Column {
            repeat(6) { week ->
                Row {
                    repeat(7) { day ->
                        val date = runtime.dateOffset(start, (week * 7 + day).toLong())
                        val enabled = !futureOnly || date >= today
                        val active = enabled && date == initial
                        val color = when {
                            !enabled -> Muted.copy(alpha = .38f)
                            active -> Color.White
                            date.take(7) == month.take(7) -> Ink
                            else -> Muted
                        }
                        Box(Modifier.weight(1f).height(44.dp).clip(CircleShape)
                            .background(if (active) Olive else if (date == today) Tint else Color.Transparent)
                            .semantics { contentDescription = runtime.formatDate(date) + " " + date.take(4) }
                            .selectable(active, enabled = enabled, role = Role.Button) { onPick(date) }, contentAlignment = Alignment.Center) {
                            Text(date.takeLast(2).toInt().toString(), color = color)
                        }
                    }
                }
            }
        }
        SoftButton("Сегодня", fill = true) { onPick(today) }
    }
}

@Composable
internal fun Choice(caption: String, selection: String, options: List<Option>, enabled: Boolean = true, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).well()
            .clickable(enabled && options.isNotEmpty(), role = Role.DropdownList) { open = true }
            .padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(options.firstOrNull { it.value == selection }?.label ?: caption, Modifier.weight(1f))
            NavigationIcon("down", 15, Muted)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, trailingIcon = {
                    if (option.value == selection) Text("✓", color = Olive)
                }, enabled = enabled, onClick = { open = false; if (option.value != selection) change(option.value) })
            }
        }
    }
}

@Composable
internal fun EditDialog(c: Controller, d: Draft, files: NativeFiles, obscured: Boolean, close: () -> Unit) {
    if (obscured) return
    var dateField by remember(d) { mutableStateOf<String?>(null) }
    val timed = d.inputs.any { it.kind == "time" }
    val expired = timed && d.pastStart(c.now)
    if (timed) LaunchedEffect(d, d.candidateKey(), expired) {
        kotlinx.coroutines.delay(350)
        if (!c.busy && d.uncertain == null && d["startTime"].length == 5 && d["endTime"].length == 5) {
            if (d.scheduling) c.candidates(d) else d.checkTime(c.runtime, c.now)
        }
    }
    DialogPanel(d.title, close) {
        if (d.uncertain == null || !d.isRecovery) d.inputs.forEach { field ->
            if (field.key == "result") {
                Hint(field.hint)
                field.options.forEach { option ->
                    val chosen = d["result"] == option.value
                    val enabled = !c.busy && d.uncertain == null
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(chosen, enabled, Role.RadioButton) { d.update("result", option.value) },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(chosen, null, Modifier.padding(horizontal = 12.dp), enabled = enabled)
                        Column {
                            Heading(option.label)
                            Hint(when (option.value) {
                                "WORKED" -> "Часть сделана, продолжим позже"
                                "COMPLETED" -> "Вся работа готова"
                                else -> "Статус работы не изменится"
                            })
                        }
                    }
                }
                d.errors["result"]?.let { Callout("Выберите результат сессии.", true) }
            } else if (field.key == "report" && d["result"].isBlank()) return@forEach
            else if (field.key == "report" && d["result"] == "COMPLETED") {
                Input("Комментарий", d.raw(field.key), { d.update(field.key, it) }, "Необязательно",
                    d.errors[field.key], "multi", !c.busy && d.uncertain == null)
            } else if (field.key == "report" && d["result"] == "NOT_STARTED") {
                Input("Причина", d.raw(field.key), { d.update(field.key, it) }, "При желании объясните, почему не приступили.",
                    d.errors[field.key], "multi", !c.busy && d.uncertain == null)
            } else when (field.kind) {
                "toggle" -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Heading(field.caption); Hint(field.hint) }
                    Switch(d[field.key] == "true", { d.update(field.key, it.toString()) }, enabled = !c.busy && d.uncertain == null)
                }
                "choice" -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Heading(field.caption)
                    if (field.hint.isNotBlank()) Hint(field.hint)
                    Choice(field.caption, d[field.key], field.options, !c.busy && d.uncertain == null) { d.update(field.key, it) }
                    d.errors[field.key]?.let { Callout(it, true) }
                }
                "time" -> if (field.key == "startTime") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        d.inputs.filter { it.kind == "time" }.forEach { time ->
                            Box(Modifier.weight(1f)) {
                                Input(time.caption, d.raw(time.key), { d.update(time.key, it) }, "", d.errors[time.key],
                                    kind = "time", enabled = !c.busy && d.uncertain == null)
                            }
                        }
                    }
                }
                "date" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Heading(field.caption)
                    if (field.hint.isNotBlank()) Hint(field.hint)
                    SoftButton(d[field.key].let { if (it.isBlank()) "Выбрать дату" else c.runtime.formatDate(it) + " " + it.take(4) }, fill = true, enabled = !c.busy && d.uncertain == null) { dateField = field.key }
                    d.errors[field.key]?.let { Callout(it, true) }
                }
                else -> Input(field.caption, d.raw(field.key), { d.update(field.key, it) }, field.hint, d.errors[field.key], field.kind,
                    enabled = !c.busy && d.uncertain == null)
            }
        }
        if (d.attachmentAllowed) {
            val current = d.file?.name ?: d.attachmentName.takeUnless { d.removeFile }
            Hint("Документ конфигурации · до 5 МБ")
            current?.takeIf(String::isNotBlank)?.let { Text(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SoftButton("Выбрать документ", enabled = !c.busy && d.uncertain == null) {
                    files.pickDocument { file ->
                        if (file != null && file.bytes.size in 1..5_000_000) d.setAttachment(file)
                        else if (file != null) d.error = "Документ должен занимать от 1 байта до 5 МБ."
                    }
                }
                if (!current.isNullOrBlank()) TextButton(onClick = d::clearAttachment, enabled = !c.busy && d.uncertain == null) { Text("Убрать") }
            }
        }
        if (d.scheduling && !expired) {
            Heading("Участники")
            when {
                d.finding -> Hint("Ищем свободных сотрудников…")
                d.error != null && d.candidates == null -> SoftButton("Повторить поиск") { c.candidates(d) }
                d.candidates != null -> Hint("Выбрано ${d.selected.size} · нужно не менее ${d.minimum}")
                else -> Hint("Укажите начало и окончание, чтобы выбрать сотрудников.")
            }
            d.candidates?.let { available ->
                if (available.isEmpty()) Hint("На весь интервал нет свободных сотрудников. Выберите другое время.")
                Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    available.forEach { candidate ->
                        val person = candidate.obj("employee")
                        val id = person.id()
                        if (id != null) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .clickable(enabled = !c.busy && d.uncertain == null, role = Role.Checkbox) { d.toggle(id) },
                            verticalAlignment = Alignment.CenterVertically) {
                            Initials(person.text("name"), id)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(person.text("name"))
                                Hint("Доступен · ${d["startTime"]}–${d["endTime"]}")
                            }
                            Checkbox(id in d.selected, null, enabled = !c.busy && d.uncertain == null)
                        }
                    }
                }
            }
        }
        d.error?.let { Callout(it, true) }
        d.checkResult?.let { Callout(it) }
        if (d.uncertain != null) {
            Hint("Перед повторной отправкой проверьте, сохранилось ли изменение. Автоматического повтора нет.")
            SoftButton(if (c.busy) "Проверяем…" else "Проверить состояние", fill = true, primary = true, enabled = !c.busy) { c.verify(d) }
            if (d.checkResult != null && !d.isRecovery) {
                TextButton(onClick = { d.uncertain = null; d.checkResult = null }, enabled = !c.busy) { Text("Вернуться к черновику") }
            }
        } else if (!d.isRecovery) {
            if (c.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            SoftButton(if (c.busy) "Сохраняем…" else d.submitTitle, primary = true, fill = true, enabled = !c.busy && !expired && !d.finding && (!d.scheduling || !d.candidates.isNullOrEmpty() && d.selected.size >= d.minimum)) { c.submit(d) }
        }
    }
    dateField?.let { key ->
        DateModal(c, d[key].ifBlank { c.runtime.now(c.zone).take(10) }, futureOnly = true, onClose = { dateField = null }) { selected ->
            d.update(key, selected); dateField = null
        }
    }
}
