package mes

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateModal(runtime: Runtime, initial: String, onClose: () -> Unit, onPick: (String) -> Unit) {
    val initialMillis = runCatching { runtime.dateMillis(initial) }.getOrNull()
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(onDismissRequest = onClose, confirmButton = {
        TextButton(onClick = { state.selectedDateMillis?.let { onPick(runtime.dateFromMillis(it)) } }, enabled = state.selectedDateMillis != null) {
            Text("Выбрать")
        }
    }, dismissButton = { TextButton(onClick = onClose) { Text("Закрыть") } }) { DatePicker(state) }
}

@Composable
internal fun Choice(caption: String, selection: String, options: List<Option>, enabled: Boolean = true, fill: Boolean = true, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SoftButton(options.firstOrNull { it.value == selection }?.label ?: caption, fill = fill, enabled = enabled) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, onClick = { open = false; change(option.value) })
            }
        }
    }
}

@Composable
internal fun EditDialog(c: Controller, d: Draft, files: NativeFiles, obscured: Boolean, close: () -> Unit) {
    if (obscured) return
    var dateField by remember(d) { mutableStateOf<String?>(null) }
    DialogPanel(d.title, close) {
        if (d.uncertain == null || !d.isRecovery) d.inputs.forEach { field ->
            if (field.key == "report" && d["result"] == "NOT_STARTED") {
                Input("Причина", d.raw(field.key), { d.update(field.key, it) }, "При желании объясните, почему не приступили.",
                    d.errors[field.key], "multi", !c.busy)
            } else when (field.kind) {
                "toggle" -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Heading(field.caption); Hint(field.hint) }
                    Switch(d[field.key] == "true", { d.update(field.key, it.toString()) }, enabled = !c.busy && d.uncertain == null)
                }
                "choice" -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Heading(field.caption)
                    Hint(field.hint)
                    Choice(field.caption, d[field.key], field.options, !c.busy && d.uncertain == null) { d.update(field.key, it) }
                    d.errors[field.key]?.let { Callout(it, true) }
                }
                "date" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Heading(field.caption)
                    Hint(field.hint)
                    SoftButton(d[field.key].ifBlank { "Выбрать дату" }, fill = true, enabled = !c.busy && d.uncertain == null) { dateField = field.key }
                    d.errors[field.key]?.let { Callout(it, true) }
                }
                else -> Column {
                    Input(field.caption, d.raw(field.key), { d.update(field.key, it) }, field.hint, d.errors[field.key], field.kind,
                        enabled = !c.busy && d.uncertain == null)
                    if (field.options.isNotEmpty()) Choice("Из существующих этапов", "", field.options, !c.busy && d.uncertain == null) { d.update(field.key, it) }
                }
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
        if (d.scheduling) {
            Heading("Участники")
            Hint("Выбрано: ${d.selected.size} · минимум: ${d.minimum}")
            SoftButton(if (d.finding) "Проверяем…" else "Проверить доступность", enabled = !d.finding && !c.busy && d.uncertain == null) {
                c.candidates(d)
            }
            d.candidates?.let { available ->
                if (available.isEmpty()) Hint("На это время сотрудники не найдены.")
                Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    available.forEach { candidate ->
                        val person = candidate.obj("employee")
                        val id = person.id()
                        val qualified = d.eligible(candidate)
                        if (id != null) Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(id in d.selected, { d.toggle(id) }, enabled = !c.busy && d.uncertain == null && (qualified || id in d.selected))
                            Column {
                                Text(person.text("name"))
                                Hint(if (qualified) "Доступен" else if (!candidate.flag("available")) "Нет доступности" else "Конфликт в плане")
                            }
                        }
                    }
                }
                val unlisted = d.selected.filter { id -> available.none { it.obj("employee").id() == id } }
                unlisted.forEach { id ->
                    TextButton(onClick = { d.toggle(id) }, enabled = !c.busy && d.uncertain == null) { Text("Убрать недоступного сотрудника №$id") }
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
            SoftButton(if (c.busy) "Сохраняем…" else d.submitTitle, primary = true, fill = true, enabled = !c.busy && !d.finding) { c.submit(d) }
        }
    }
    dateField?.let { key ->
        DateModal(c.runtime, d[key].ifBlank { c.day }, onClose = { dateField = null }) { selected ->
            d.update(key, selected); dateField = null
        }
    }
}
