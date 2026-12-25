package mes.android

import android.content.Context
import android.content.pm.PackageManager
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.net.InetAddress
import java.net.URI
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

    private val platformFiles = object : NativeFiles {
        override fun pickDocument(callback: (Transfer?) -> Unit) { selectedDocument = callback; chooseDocument.launch(arrayOf("*/*")) }
        override fun saveDocument(file: Transfer, callback: (Boolean) -> Unit) { output = file to callback; saveDocument.launch(file.name) }
    }

    override fun onStart() {
        super.onStart()
        holder.controller.visible = true
    }

    override fun onStop() {
        holder.controller.visible = false
        super.onStop()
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
    override val defaultServer = if (debug && mes.android.BuildConfig.LOCAL_LAB) "http://127.0.0.1:8080" else super.defaultServer
    override fun preference(key: String) = prefs.getString(key, null)
    override fun preference(key: String, value: String) { prefs.edit().putString(key, value).apply() }
}
