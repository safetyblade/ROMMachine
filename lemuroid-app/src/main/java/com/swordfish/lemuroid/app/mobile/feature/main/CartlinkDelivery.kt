package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Only the assigned built-in provider on its existing, nonce-bound port can see these records. */
internal class CartlinkDelivery(context: Context, workspace: String, companion: String, private val nonce: String) {
    private val store = context.getSharedPreferences("cartlink-delivery-$workspace-$companion", 0)

    private fun response(type: String) = JSONObject().put("v", 2).put("type", type).put("nonce", nonce)

    fun status(
        stage: String,
        detail: String,
    ) = response("pin-status").put("stage", stage).put("detail", detail).toString()

    fun saved(card: CartlinkReference): Boolean =
        store.edit().putString("pending", identity(card)).putString("title", card.title)
            .putString("stage", "persisted").commit()

    fun previous(): String? =
        store.getString("stage", null)?.let {
            status(it, "Last pin · " + store.getString("title", ""))
        }

    fun drawn(card: CartlinkReference): Boolean {
        if (store.getString("pending", null) != identity(card)) return false
        store.edit().remove("pending").putString("stage", "rendered").apply()
        return true
    }

    private fun identity(card: CartlinkReference) = UUID.nameUUIDFromBytes(card.toJson().toByteArray()).toString()

    // Small, opaque per-playlist records. No arbitrary preferences, paths, or standalone database access.
    fun library(
        raw: String,
        send: (String) -> Unit,
    ): Boolean {
        if (raw.toByteArray().size > 4096) return false
        val msg = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        if (msg.optString("type") != "playlist-library" || msg.optString("nonce") != nonce) return false
        val id = msg.optInt("requestId")
        val reply = response("playlist-result").put("requestId", id)
        val ok =
            runCatching {
                require(id in 1..100000 && msg.getInt("v") == 2)
                val key = msg.getString("key")
                require(key.matches(Regex("draft|cartlink-[a-f0-9-]{16,40}")))
                val slot = "list-$key"
                when (msg.getString("op")) {
                    "read" -> {
                        if (key == "draft") {
                            store.all.keys.filter { it.startsWith("list-cartlink-") }.forEach {
                                send(response("playlist-row").put("value", store.getString(it, null)).toString())
                            }
                        }
                        reply.put("value", store.getString(slot, null))
                    }
                    "write" -> {
                        val value = msg.get("value") as String
                        require(value.toByteArray().size <= 3200)
                        require(
                            key == "draft" || store.contains(slot) ||
                                store.all.keys.count { it.startsWith("list-cartlink-") } < 48,
                        )
                        check(store.edit().putString(slot, value).commit())
                    }
                    "delete" -> check(store.edit().remove(slot).commit())
                    else -> error("Unsupported request")
                }
            }.isSuccess
        send(reply.put("ok", ok).toString())
        return true
    }
}

@Composable
internal fun Modifier.confirmCardDraw(
    workspace: String,
    card: CartlinkReference?,
): Modifier {
    if (card == null) return this
    val context = LocalContext.current
    val view = LocalView.current
    val delivery =
        remember(workspace, card.companionId) {
            CartlinkDelivery(context, workspace, card.companionId, "")
        }
    val reported = remember(workspace, card) { AtomicBoolean() }
    return drawWithContent {
        drawContent()
        // Record the completed draw before the gameplay view can detach or change configuration.
        if (size.width > 0 && size.height > 0 && reported.compareAndSet(false, true) && delivery.drawn(card)) {
            view.post {
                if (view.isShown) {
                    android.widget.Toast.makeText(context, "Pinned · " + card.title, android.widget.Toast.LENGTH_SHORT)
                        .show()
                }
            }
        }
    }
}
