package mes

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.FileDialog
import java.awt.Frame
import java.io.ByteArrayOutputStream
import java.io.File
import java.awt.image.BufferedImage
import java.util.Base64
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

private class DesktopRuntime : JvmRuntime(localHttp = true) {
    private val prefs = Preferences.userRoot().node("ru/e1exus/mes")
    override val defaultServer = System.getenv("MES_API_URL") ?: "http://127.0.0.1:8080"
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

    private fun storage(key: String): File {
        val root = System.getenv("XDG_DATA_HOME")?.let(::File) ?: File(System.getProperty("user.home"), ".local/share")
        val name = Base64.getUrlEncoder().withoutPadding().encodeToString(key.encodeToByteArray())
        return File(root, "mes/avatars/$name.png")
    }
    override fun avatar(key: String): ImageBitmap? = runCatching { storage(key).readBytes().decodeToImageBitmap() }.getOrNull()
    override fun changeAvatar(key: String, callback: () -> Unit) {
        val file = select("Выбрать изображение", FileDialog.LOAD) ?: return
        if (file.length() !in 1..5_000_000) return
        val source = runCatching { ImageIO.read(file) }.getOrNull() ?: return
        val bitmap = BufferedImage(144, 144, BufferedImage.TYPE_INT_ARGB)
        val g = bitmap.createGraphics()
        try {
            val side = minOf(source.width, source.height)
            val x = (source.width - side) / 2
            val y = (source.height - side) / 2
            g.drawImage(source, 0, 0, 144, 144, x, y, x + side, y + side, null)
        } finally {
            g.dispose()
        }
        runCatching {
            val output = storage(key)
            output.parentFile.mkdirs()
            output.writeBytes(ByteArrayOutputStream().apply { ImageIO.write(bitmap, "png", this) }.toByteArray())
        }.onSuccess { callback() }
    }

    override fun removeAvatar(key: String) { storage(key).delete() }
}

fun main() = application {
    val work = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val controller = remember { Controller(DesktopRuntime(), work) }
    DisposableEffect(Unit) { onDispose(work::cancel) }
    Window(onCloseRequest = ::exitApplication, title = "Управление производством", state = rememberWindowState(position = WindowPosition(Alignment.Center), width = 1100.dp, height = 760.dp)) {
        MesApp(controller, remember(window) { DesktopFiles(window) })
    }
}
