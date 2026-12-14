package com.swordfish.lemuroid.app.mobile.feature.main

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal const val PIN_TITLE = "cartlink.title"
internal const val PIN_BODY = "cartlink.body"
internal const val CONSULT = "cartlink.consult"
private val origin = Uri.parse(CartlinkExtension.POKEDECK.url)

private fun policy(context: Context) = File(context.filesDir, "cartdeck/cartlink.disabled")

private fun juniorPolicy(context: Context) = File(context.filesDir, "cartdeck/cartlink.junior.enabled")

internal fun companionEnabled(context: Context) = !policy(context).exists()

internal fun setCompanionEnabled(
    context: Context,
    enabled: Boolean,
) {
    val file = policy(context)
    file.parentFile?.mkdirs()
    if (enabled) file.delete() else file.createNewFile()
}

internal fun juniorCompanionAllowed(context: Context) = juniorPolicy(context).exists()

internal fun setJuniorCompanionAllowed(
    context: Context,
    allowed: Boolean,
) {
    val file = juniorPolicy(context)
    file.parentFile?.mkdirs()
    if (allowed) file.createNewFile() else file.delete()
}

internal fun activeProfileMayUseCompanion(context: Context): Boolean {
    if (!companionEnabled(context)) return false
    val kind = ProfileRuntimeResolver.activeIdentity(context).kind
    return kind != ProfileKind.JUNIOR || juniorCompanionAllowed(context)
}

internal fun settings(
    context: Context,
    game: Game,
) = File(
    context.filesDir,
    "cartdeck/companions/" +
        UUID.nameUUIDFromBytes(
            (ProfileRuntimeResolver.activeIdentity(context).profileId + ":" + game.cartridgeId).toByteArray(),
        ),
)

internal fun generation(
    context: Context,
    game: Game,
) = runCatching {
    settings(context, game).readText().toInt().takeIf { it in 1..9 }
}.getOrNull()

internal fun inferredGeneration(game: Game): Int? {
    val text = "${game.displayName()} ${game.title} ${game.fileName}".lowercase()
    return when {
        Regex("\\b(sun|moon|ultra sun|ultra moon)\\b").containsMatchIn(text) -> 7
        Regex("\\b(omega ruby|alpha sapphire|pokemon x|pokemon y|pokémon x|pokémon y)\\b").containsMatchIn(text) -> 6
        Regex("\\b(black 2|white 2|black|white)\\b").containsMatchIn(text) && game.systemId == "nds" -> 5
        Regex("\\b(diamond|pearl|platinum|heartgold|soulsilver)\\b").containsMatchIn(text) -> 4
        Regex("\\b(ruby|sapphire|emerald|firered|leafgreen|fire red|leaf green)\\b").containsMatchIn(text) -> 3
        Regex("\\b(gold|silver|crystal)\\b").containsMatchIn(text) && game.systemId in setOf("gb", "gbc") -> 2
        Regex("\\b(red|blue|yellow|green)\\b").containsMatchIn(text) && game.systemId in setOf("gb", "gbc") -> 1
        else -> null
    }
}

internal fun eligible(
    context: Context,
    game: Game,
): Boolean {
    val pokemonPattern = Regex("pok[eé]mon|pocket monsters", RegexOption.IGNORE_CASE)
    return android.os.Build.VERSION.SDK_INT >= 24 &&
        activeProfileMayUseCompanion(context) &&
        (
            pokemonPattern.containsMatchIn(game.displayName()) ||
                pokemonPattern.containsMatchIn(game.title) ||
                pokemonPattern.containsMatchIn(game.fileName) ||
                generation(context, game) != null
        )
}

@Composable
internal fun CartridgeCompanion(game: Game) {
    val context = LocalContext.current
    if (!activeProfileMayUseCompanion(context)) return
    var gen by remember(game.cartridgeId) { mutableStateOf(generation(context, game) ?: 0) }
    var edit by remember { mutableStateOf(false) }
    TextButton(onClick = {
        edit = !edit
    }) { Text("CARTLINK · " + if (gen == 0) "Choose rules for a Pokémon cartridge" else "PokeDeck · Gen $gen") }
    if (edit) {
        Column {
            Text("Choose the generation this cartridge uses. Choose Auto to clear a manual match.")
            for (group in (0..9).chunked(5)) Row {
                for (number in group) TextButton(onClick = {
                    val file = settings(context, game)
                    file.parentFile?.mkdirs()
                    if (number == 0) file.delete() else file.writeText(number.toString())
                    gen = number
                    edit = false
                }) { Text(if (number == 0) "Auto" else "$number") }
            }
        }
    }
}

internal data class ReferenceCard(val title: String, val body: String)

internal fun parseCard(
    raw: String,
    nonce: String,
): ReferenceCard? {
    if (raw.length > 2048 || raw.toByteArray().size > 2048) return null
    return runCatching {
        val obj = JSONObject(raw)
        require(obj.length() == 5 && obj.get("v") == 1 && obj.get("type") == "pin" && obj.get("nonce") == nonce)

        fun field(
            name: String,
            max: Int,
        ): String {
            val text = obj.get(name) as String
            require(
                text.isNotBlank() && text.length <= max && text.none { it.isISOControl() || it in '\u202a'..'\u202e' },
            )
            return text
        }
        ReferenceCard(field("title", 64), field("body", 320))
    }.getOrNull()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun Consult(
    game: Game,
    close: () -> Unit,
    pin: (ReferenceCard) -> Unit,
) {
    val context = LocalContext.current
    val isJunior = remember { ProfileRuntimeResolver.activeIdentity(context).kind == ProfileKind.JUNIOR }
    var attempt by remember { mutableStateOf(0) }
    BackHandler { close() }
    key(attempt) {
        val nonce = remember { UUID.randomUUID().toString() }
        val resolvedGen = remember(game.cartridgeId) { generation(context, game) ?: inferredGeneration(game) }
        val target =
            remember(resolvedGen) {
                origin.buildUpon().appendQueryParameter(
                    "cartlink",
                    "1",
                ).appendQueryParameter(
                    "embed",
                    "1",
                ).appendQueryParameter("gen", resolvedGen?.toString() ?: "auto").fragment(nonce).build()
            }
        var failed by remember { mutableStateOf(false) }
        val resources = remember { CompanionResources() }
        var ready by remember { mutableStateOf(false) }
        var browser by remember { mutableStateOf<WebView?>(null) }
        var port by remember { mutableStateOf<WebMessagePort?>(null) }
        DisposableEffect(failed) {
            onDispose {
                port?.close()
                port = null
                browser?.apply {
                    stopLoading()
                    destroy()
                }
                browser = null
            }
        }
        LaunchedEffect(nonce) {
            kotlinx.coroutines.delay(20000)
            if (!ready) failed = true
        }
        Column(Modifier.fillMaxSize()) {
            TextButton(onClick = close) { Text("Close and resume") }
            if (failed) {
                Text("PokeDeck could not connect. Your game is paused. Check your connection or try again.")
                TextButton(onClick = { attempt++ }) { Text("Retry") }
                if (!isJunior) {
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, origin)) }
                    }) { Text("Open in browser") }
                }
            } else {
                if (!ready) Text("Opening PokeDeck…")
                AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { ctx ->
                    WebView(ctx).apply {
                        browser = this
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                        webViewClient =
                            object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ) = true

                                @Deprecated("Legacy WebView")
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    url: String,
                                ) = true

                                override fun shouldInterceptRequest(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): WebResourceResponse? {
                                    val uri = request.url
                                    val allowed = permittedResource(uri, request)
                                    if (allowed) return resources.fetch(uri)
                                    return WebResourceResponse("text/plain", "UTF-8", "".byteInputStream())
                                }

                                override fun onReceivedError(
                                    view: WebView,
                                    request: WebResourceRequest,
                                    error: android.webkit.WebResourceError,
                                ) {
                                    if (request.isForMainFrame && browser === view)failed = true
                                }

                                override fun onPageFinished(
                                    view: WebView,
                                    url: String,
                                ) {
                                    if (browser !== view || failed || port != null || url != target.toString())return
                                    val channels = view.createWebMessageChannel()
                                    port = channels[0]
                                    var remaining = 8
                                    channels[0].setWebMessageCallback(
                                        object : WebMessagePort.WebMessageCallback() {
                                            override fun onMessage(
                                                sender: WebMessagePort,
                                                message: WebMessage,
                                            ) {
                                                if (sender !== port || --remaining < 0) {
                                                    sender.close()
                                                    return
                                                }
                                                if (!ready) {
                                                    ready = message.data == "ready/1/$nonce"
                                                    return
                                                }
                                                val card = parseCard(message.data ?: return, nonce) ?: return
                                                sender.close()
                                                port = null
                                                if (eligible(ctx, game))pin(card)
                                            }
                                        },
                                    )
                                    view.postWebMessage(WebMessage("cartlink/1/$nonce", arrayOf(channels[1])), origin)
                                }
                            }
                        loadUrl(target.toString())
                    }
                })
            }
        }
    }
}

private fun permittedResource(
    uri: Uri,
    request: WebResourceRequest,
): Boolean {
    if (uri.scheme != "https" || request.method != "GET") return false
    if (request.isForMainFrame) return uri.encodedAuthority == origin.host && uri.path == "/"
    return when (uri.encodedAuthority) {
        origin.host -> true
        "pokeapi.co" -> uri.path?.startsWith("/api/v2/") == true
        "raw.githubusercontent.com" -> uri.path?.startsWith("/PokeAPI/sprites/") == true
        else -> false
    }
}
