package com.swordfish.lemuroid.app.mobile.feature.main

import android.annotation.SuppressLint
import android.util.Base64
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreActivity
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import org.json.JSONObject

// Only the packaged SDK executes here. No plugin navigation, file access, network or JS interfaces.
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun CompanionCreator(
    modifier: Modifier,
    games: List<com.swordfish.lemuroid.lib.library.db.entity.Game>,
    original: String?,
    assignedTargets: Set<String>,
    close: () -> Unit,
    review: (String, CartlinkDataPack, Set<String>) -> Unit,
    export: (String, CartlinkDataPack) -> Unit,
) {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val stages = listOf("Games", "Build dashboard", "Customise", "Preview and install")
    var step by remember { mutableStateOf(if (original == null) 0 else 2) }
    val theme = MaterialTheme.colorScheme
    val colours =
        listOf(theme.background, theme.surface, theme.onSurface, theme.primary, theme.onPrimary)
            .joinToString { "'#%06x'".format(it.toArgb() and 0xffffff) }
    val browser =
        remember(context) {
            WebView(context).apply {
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.domStorageEnabled = false
                settings.javaScriptEnabled = true
                webChromeClient = WebChromeClient()
                webViewClient =
                    object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ) = true

                        override fun onPageFinished(
                            view: WebView,
                            url: String,
                        ) {
                            if (loaded)return
                            val input = original?.let { Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP) }
                            val seed =
                                if (input == null) {
                                    "freshCompanion();"
                                } else {
                                    "replacePack(parsePack(new TextDecoder().decode(" +
                                        "Uint8Array.from(atob('$input'), c=>c.charCodeAt(0)))));"
                                }
                            view.evaluateJavascript("(()=>{try{" + seed + "return !!pack}catch(e){return false}})()") {
                                loaded = it == "true"
                                if (!loaded) error = "Cannot edit this pack. Original unchanged."
                            }
                        }
                    }
                val html = context.assets.open("cartlink-creator.html").bufferedReader().use { it.readText() }
                val wizard = context.assets.open("cartlink-steps.js").bufferedReader().use { it.readText() }
                loadDataWithBaseURL(
                    "https://creator.invalid/",
                    html + "<script>$wizard</script>",
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        }
    DisposableEffect(browser) {
        onDispose {
            browser.stopLoading()
            browser.destroy()
        }
    }

    fun deliver(action: (String, CartlinkDataPack, Set<String>) -> Unit) {
        if (!CartlinkPackStore.allowed(context))return
        browser.evaluateJavascript(
            "(()=>{try{return {raw:serializePack(releasePack(pack)),ids:targets().map(g=>g.key)}}" +
                "catch(e){renderValidation();return null}})()",
        ) { result ->
            val data =
                runCatching {
                    val response = JSONObject(result)
                    val raw = response.getString("raw")
                    val ids = response.getJSONArray("ids")
                    Triple(raw, CartlinkPackStore.parse(raw), List(ids.length()) { ids.getString(it) }.toSet())
                }.getOrNull()
            if (data == null) {
                step = stages.lastIndex
                error = "Check the issues listed in Preview."
            } else {
                error = ""
                action(data.first, data.second, data.third)
            }
        }
    }
    LaunchedEffect(loaded, games) {
        if (loaded) {
            val titles =
                org.json.JSONArray(
                    games.sortedBy { it.displayName() }.map {
                        JSONObject().put("title", it.displayName()).put("platform", it.systemId)
                            .put("key", it.cartridgeId).put("chosen", it.cartridgeId in assignedTargets)
                    },
                ).toString()
            val encoded = Base64.encodeToString(titles.toByteArray(), Base64.NO_WRAP)
            browser.evaluateJavascript(
                "shelfFromBase64('$encoded')",
                null,
            )
        }
    }
    LaunchedEffect(loaded, step, colours) {
        if (loaded) browser.evaluateJavascript("creatorStep($step, $colours)", null)
    }

    fun back() {
        error = ""
        if (step == 0) leaving = true else step--
    }
    BackHandler { back() }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Leave Creator?") },
            text = { Text("Changes that haven't been exported or installed will be lost.") },
            confirmButton = { OutlinedButton(onClick = close) { Text("Leave") } },
            dismissButton = { Button(onClick = { leaving = false }) { Text("Keep editing") } },
        )
    }
    Column(modifier.fillMaxSize()) {
        Text(
            "CARTLINK Creator · ${step + 1}/${stages.size} · ${stages[step]}",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp), onClick = {
                back()
            }) { Text("Back") }
            OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp), onClick = {
                context.startActivity(HelpCentreActivity.intent(context, "cartlink_creator"))
            }) { Text("Help") }
            if (step < stages.lastIndex) {
                Button(
                    modifier =
                        Modifier.weight(
                            1.4f,
                        ),
                    contentPadding = PaddingValues(2.dp),
                    enabled = loaded,
                    onClick = {
                        step++
                    },
                ) { Text("Continue") }
                if (step < stages.lastIndex - 1) {
                    OutlinedButton(
                        modifier =
                            Modifier.weight(
                                1.4f,
                            ),
                        contentPadding = PaddingValues(2.dp),
                        enabled = loaded,
                        onClick = {
                            step = stages.lastIndex
                        },
                    ) { Text("Review") }
                }
            } else {
                OutlinedButton(
                    modifier =
                        Modifier.weight(
                            1.4f,
                        ),
                    contentPadding = PaddingValues(2.dp),
                    enabled = loaded,
                    onClick = {
                        deliver { raw, pack, _ -> export(raw, pack) }
                    },
                ) { Text("Export") }
                Button(
                    modifier =
                        Modifier.weight(
                            1.4f,
                        ),
                    contentPadding = PaddingValues(2.dp),
                    enabled = loaded,
                    onClick = {
                        deliver(review)
                    },
                ) { Text("Install…") }
            }
        }
        if (error.isNotEmpty())Text(error)
        AndroidView(factory = { browser }, modifier = Modifier.fillMaxWidth().weight(1f))
    }
}
