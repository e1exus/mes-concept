package mes.android

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mes.Controller
import mes.JvmRuntime
import mes.MesApp
import mes.NativeFiles
import mes.Transfer

class MainActivity : ComponentActivity() {
    private val holder by viewModels<Holder> {
        viewModelFactory { initializer { Holder(AndroidRuntime(applicationContext, applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)) } }
    }
    private var selectedDocument: ((Transfer?) -> Unit)? = null
    private var output: Pair<Transfer, (Boolean) -> Unit>? = null
    private var selectedAvatar: Pair<String, () -> Unit>? = null
    private var pendingLogin: (() -> Unit)? = null
    private var checkingNetwork = false
    private val networkPermission = "android.permission.ACCESS_LOCAL_NETWORK"
    private val allowLan = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        val login = pendingLogin
        pendingLogin = null
        if (allowed) login?.invoke()
        else holder.controller.message("Для локального сервера разрешите доступ к ближайшим устройствам в настройках приложения.")
    }

    private fun connect(server: String, login: () -> Unit) {
        if (Build.VERSION.SDK_INT < 37 || checkSelfPermission(networkPermission) == PackageManager.PERMISSION_GRANTED) {
            login()
            return
        }
        if (checkingNetwork || pendingLogin != null) return
        checkingNetwork = true
        lifecycleScope.launch {
            val lan = withContext(Dispatchers.IO) {
                val host = runCatching { URI(server.trim()).host }.getOrNull()
                host != null && (host.endsWith(".local", ignoreCase = true) ||
                    runCatching { InetAddress.getAllByName(host).any { address ->
                        address.isSiteLocalAddress || address.isLinkLocalAddress ||
                            (address.address.size == 16 && (address.address[0].toInt() and 0xfe) == 0xfc)
                    } }.getOrDefault(false))
            }
            checkingNetwork = false
            if (lan) {
                pendingLogin = login
                allowLan.launch(networkPermission)
            } else login()
        }
    }


    private val chooseDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val callback = selectedDocument
        selectedDocument = null
        callback?.invoke(uri?.let {
            runCatching {
                val name = contentResolver.query(it, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: "configuration"
                val bytes = contentResolver.openInputStream(it)?.use { stream -> stream.readNBytes(5_000_001) } ?: return@let null
                Transfer(name, bytes)
            }.getOrNull()
        })
    }

    private val saveDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val selection = output
        output = null
        if (selection != null) {
            val saved = uri != null && runCatching {
                checkNotNull(contentResolver.openOutputStream(uri)).use { it.write(selection.first.bytes) }
            }.isSuccess
            selection.second(saved)
        }
    }

    private val chooseAvatar = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val selection = selectedAvatar
        selectedAvatar = null
        if (uri != null && selection != null) runCatching {
            val bytes = checkNotNull(contentResolver.openInputStream(uri)).use { it.readNBytes(5_000_001) }
            require(bytes.size in 1..5_000_000)
            val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
            val sample = (minOf(info.outWidth, info.outHeight) / 288).coerceAtLeast(1)
            val bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }))
            val side = minOf(bitmap.width, bitmap.height)
            val crop = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
            val small = Bitmap.createScaledBitmap(crop, 144, 144, true)
            avatarFile(selection.first).outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.onSuccess { selection.second() }
    }

    private fun avatarFile(key: String): File {
        val name = Base64.getUrlEncoder().withoutPadding().encodeToString(key.encodeToByteArray())
        return File(filesDir, "avatars").apply { mkdirs() }.resolve("$name.png")
    }

    private val platformFiles = object : NativeFiles {
        override fun pickDocument(callback: (Transfer?) -> Unit) { selectedDocument = callback; chooseDocument.launch(arrayOf("*/*")) }
        override fun saveDocument(file: Transfer, callback: (Boolean) -> Unit) { output = file to callback; saveDocument.launch(file.name) }
        override fun avatar(key: String): ImageBitmap? = BitmapFactory.decodeFile(avatarFile(key).absolutePath)?.asImageBitmap()
        override fun changeAvatar(key: String, callback: () -> Unit) {
            selectedAvatar = key to callback
            chooseAvatar.launch(arrayOf("image/png", "image/jpeg", "image/webp"))
        }
        override fun removeAvatar(key: String) { avatarFile(key).delete() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        setContent { MesApp(holder.controller, platformFiles, ::connect) { enabled, goBack -> BackHandler(enabled, goBack) } }
    }
}

private class Holder(runtime: AndroidRuntime) : ViewModel() {
    val controller = Controller(runtime, viewModelScope)
}

private class AndroidRuntime(context: Context, debug: Boolean) : JvmRuntime(localHttp = debug) {
    private val prefs = context.getSharedPreferences("mes", Context.MODE_PRIVATE)
    override val defaultServer = "http://10.0.2.2:8080"
    override fun preference(key: String) = prefs.getString(key, null)
    override fun preference(key: String, value: String) { prefs.edit().putString(key, value).apply() }
}
