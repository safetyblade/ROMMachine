package com.swordfish.lemuroid.app.shared.support

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.app.mobile.feature.product.LocalSafeSavePalette
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme

/**
 * Canonical CARTDECK Compose wrapper for Support and diagnostic surfaces.
 * Reads the player's saved [ShelfAppearance] and applies CARTDECK's canonical
 * amethyst purple, antique gold, and warm cream brand palette under SIGNATURE
 * while respecting alternate saved themes (such as Light ivory).
 */
@Composable
internal fun SupportSignature(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val savedAppearance = remember(context) { ShelfStore.readSavedAppearance(context) }
    CartridgeLibraryTheme(appearance = savedAppearance) {
        CartdeckSafeSaveTheme(content = content)
    }
}

@Composable
internal fun SupportSignatureHeader(
    title: String,
    detail: String,
) {
    val palette = LocalSafeSavePalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        contentColor = palette.creamInk,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                painterResource(R.drawable.cartdeck_wordmark_native),
                contentDescription = "CARTDECK",
                tint = palette.creamInk,
                modifier = Modifier.width(160.dp).height(34.dp),
            )
            Text(title, style = MaterialTheme.typography.headlineSmall, color = palette.goldAccent)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = palette.mutedInk)
        }
    }
}
