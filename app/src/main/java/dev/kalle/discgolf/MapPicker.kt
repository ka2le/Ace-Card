package dev.kalle.discgolf

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray

@SuppressLint("SetJavaScriptEnabled")
@Composable fun MapPicker(initial: Point?, choose: (Point) -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false; settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest, failure: android.webkit.WebResourceError) {
                    if (request.isForMainFrame) error = uiText("Map could not be loaded. Check your connection or use current location.", "Det gick inte att läsa in kartan. Kontrollera anslutningen eller använd din nuvarande position.")
                }
            }
            val point = initial ?: Point(20.0, 0.0)
            val html = context.assets.open(uiText("map.html", "map-sv.html")).bufferedReader().use { it.readText() }
                .replace("INITIAL_LAT", point.lat.toString()).replace("INITIAL_LON", point.lon.toString()).replace("INITIAL_ZOOM", if (initial == null) "2" else "16")
            loadDataWithBaseURL("https://tile.openstreetmap.org/", html, "text/html", "UTF-8", null)
        }
    }
    DisposableEffect(web) { onDispose { web.destroy() } }
    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
            Column {
                PageHeader(uiText("Course location", "Banans plats"), dismiss)
                androidx.compose.ui.viewinterop.AndroidView(factory = { web }, modifier = Modifier.weight(1f).fillMaxWidth())
                error?.let { Notice(it) }
                Action(uiText("Use this location", "Använd den här platsen"), Modifier.fillMaxWidth().padding(16.dp)) {
                    web.evaluateJavascript("JSON.stringify([center.lat,center.lon])") { raw ->
                        runCatching {
                            val text = org.json.JSONTokener(raw).nextValue() as String
                            val a = JSONArray(text); Point(a.getDouble(0), a.getDouble(1))
                        }.onSuccess(choose).onFailure { error = uiText("Choose a point on the map, then try again.", "Välj en punkt på kartan och försök igen.") }
                    }
                }
            }
        }
    }
}
