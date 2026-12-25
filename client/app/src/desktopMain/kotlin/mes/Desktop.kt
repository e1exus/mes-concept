package mes

import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.prefs.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

private class DesktopRuntime : JvmRuntime(localHttp = true) {
    private val prefs = Preferences.userRoot().node("ru/e1exus/mes")
    override val defaultServer = System.getenv("MES_API_URL") ?: super.defaultServer
    override fun preference(key: String) = prefs.get(key, null)
    override fun preference(key: String, value: String) { prefs.put(key, value) }
}

private class DesktopFiles(private val frame: Frame) : NativeFiles {
    private fun select(title: String, mode: Int, name: String? = null): File? {
        val dialog = FileDialog(frame, title, mode)
        return try {
            dialog.file = name
            dialog.isVisible = true
            val file = dialog.file ?: return null
            File(dialog.directory, file)
        } finally {
            dialog.dispose()
        }
    }

    override fun pickDocument(callback: (Transfer?) -> Unit) {
        callback(select("Выбрать документ конфигурации", FileDialog.LOAD)?.let {
            val bytes = runCatching { it.inputStream().use { stream -> stream.readNBytes(5_000_001) } }.getOrNull()
            bytes?.let { value -> Transfer(it.name, value) }
        })
    }

    override fun saveDocument(file: Transfer, callback: (Boolean) -> Unit) {
        callback(select("Сохранить документ", FileDialog.SAVE, file.name)?.let {
            runCatching { it.writeBytes(file.bytes) }.isSuccess
        } == true)
    }
}

fun main() = application {
    val work = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val controller = remember { Controller(DesktopRuntime(), work) }
    DisposableEffect(Unit) { onDispose(work::cancel) }
    Window(onCloseRequest = ::exitApplication, onPreviewKeyEvent = {
        if (it.key != Key.F5 || it.type != KeyEventType.KeyDown) false
        else { controller.refreshCurrent(); true }
    }, title = "Управление производством", state = rememberWindowState(position = WindowPosition(Alignment.Center), width = 1100.dp, height = 760.dp)) {
        MesApp(controller, remember(window) { DesktopFiles(window) })
    }
}
